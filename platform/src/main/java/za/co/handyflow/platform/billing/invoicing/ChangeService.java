package za.co.handyflow.platform.billing.invoicing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.billing.application.internal.ModuleService;
import za.co.handyflow.platform.billing.domain.model.TenantModule;
import za.co.handyflow.platform.billing.domain.repository.TenantModuleRepository;
import za.co.handyflow.platform.billing.invoicing.SubscriptionEvents.Actor;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A company changing what it takes: preview first, then the same thing for real.
 *
 * The preview makes the change in a transaction, reads the figures and rolls everything back. The change does the same work and commits, and is
 * refused when its figures differ from the preview. So the amount shown is the amount charged, without a second copy of the rules.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeService {

    static final Duration QUOTE_VALID = Duration.ofMinutes(30);
    static final String LEASE = "billing-scheduled-changes";
    private static final List<String> TIERS = List.of("STARTER", "GROWTH", "BUSINESS", "ENTERPRISE");

    public enum Kind { ADD_MODULE, CHANGE_TIER, REMOVE_MODULE, CHANGE_PLAN, CHANGE_PERIOD }

    /** @param plan the platform tier, for CHANGE_PLAN @param period MONTHLY or ANNUAL; empty keeps what it is */
    public record Request(Kind kind, String moduleKey, String tier, String plan, String period, String discountCode) {}

    /** Money as text with two decimals. */
    public record Money(String exVat, String vat, String incVat, String reason) {
        static Money of(InvoiceMath.Totals t, String reason) { return new Money(t.exVat().toPlainString(), t.vat().toPlainString(), t.incVat().toPlainString(), reason); }
    }

    public record Line(String description, String gross, String discount, String discountSource, String net) {
        static Line of(BillingLine l) { return new Line(l.description(), l.gross().toPlainString(), l.discountAmount().toPlainString(), l.discountSource(), l.net().toPlainString()); }
    }

    /** @param kind SEATS, or UNITS for what a module is priced by @param unit what is counted, for UNITS @param extra what the units above the limit cost a month, charged afterwards; null when nothing */
    public record Impact(String kind, int used, Integer limit, String unit, Money extra) {
        public Impact(String kind, int used, Integer limit) { this(kind, used, limit, null, null); }
    }

    public record Step(UUID id, String kind, String moduleKey, String tier, String effectiveOn, String status) {}

    /**
     * @param effective NOW, LATER or MIXED @param current next month's invoice without the change @param next with it
     * @param difference next less current; below zero when the company will pay less
     * @param chargeNow what is charged for the rest of this period @param invoiceNumber set when the change was made and something was charged
     */
    public record Result(UUID quoteId, Instant expiresAt, String effective, String currency, Money current, Money next, Money difference, Money chargeNow, List<Line> nextLines, List<Line> chargeLines,
                         List<Step> changes, List<Impact> impact, String invoiceNumber) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final EntityManager entities;
    private final TenantModuleRepository modules;
    private final ModuleService moduleService;
    private final TierBillingFacade tiers;
    private final BillingStateReader reader;
    private final InvoiceEngine engine;
    private final SubscriptionInvoices invoices;
    private final BillingSettings settings;
    private final SubscriptionEvents events;
    private final SchedulerLease lease;
    private final ObjectMapper json;
    private final PlatformSeats seatCount;
    private final ModuleUsage usage;
    private final Clock clock;

    // ── Preview and change ───────────────────────────────────────────────────────

    public Result preview(UUID tenant, List<Request> changes, UUID user) {
        if (changes == null || changes.isEmpty() || changes.size() > 20) throw bad("Give 1 to 20 changes", "CHANGES_REQUIRED");
        Result r = tx.execute(s -> {
            s.setRollbackOnly();
            return make(tenant, changes, null, user);
        });
        UUID quote = UUID.randomUUID();
        Instant now = clock.instant(), until = now.plus(QUOTE_VALID);
        tx.executeWithoutResult(s -> jdbc.update("INSERT INTO billing_quotes (id, tenant_id, changes, fingerprint, created_by, created_at, expires_at) VALUES (?, ?, ?::jsonb, ?, ?, ?, ?)",
                quote, tenant, text(changes), fingerprint(r), user, Timestamp.from(now), Timestamp.from(until)));
        return with(r, quote, until, null);
    }

    /** Makes the previewed change. The same quote again gives the first answer and changes nothing. */
    public Result confirm(UUID tenant, UUID quoteId, UUID user) {
        UUID[] made = new UUID[1];
        Result result = tx.execute(s -> {
            engine.lock(tenant);
            List<Map<String, Object>> found = jdbc.queryForList("SELECT changes::text AS changes, fingerprint, expires_at, used_at, result::text AS result FROM billing_quotes WHERE id = ? AND tenant_id = ? FOR UPDATE", quoteId, tenant);
            if (found.isEmpty()) throw notFound();
            Map<String, Object> q = found.get(0);
            if (q.get("used_at") != null) return read((String) q.get("result"), Result.class);
            if (((Timestamp) q.get("expires_at")).toInstant().isBefore(clock.instant())) throw conflict("This price is more than 30 minutes old. Look at the change again", "QUOTE_EXPIRED");
            Result r = make(tenant, List.of(read((String) q.get("changes"), Request[].class)), quoteId, user);
            if (!fingerprint(r).equals(q.get("fingerprint"))) throw conflict("Something changed since you looked. Look at the change again before you confirm", "QUOTE_CHANGED");
            InvoiceEngine.Made invoice = r.chargeLines().isEmpty() ? InvoiceEngine.Made.NOTHING : engine.forChange(tenant, quoteId, engine.today(), InvoiceEngine.Actor.SYSTEM);
            made[0] = invoice.id();
            Result done = with(r, quoteId, null, invoice.number());
            jdbc.update("UPDATE billing_quotes SET used_at = ?, result = ?::jsonb WHERE id = ?", Timestamp.from(clock.instant()), text(done), quoteId);
            return done;
        });
        if (made[0] != null && settings.autoSend()) {
            try { invoices.send(made[0], InvoiceEngine.Actor.SYSTEM); }
            catch (RuntimeException e) { log.error("[BILLING] invoice {} was made but not sent", made[0], e); }   // staff see it as a draft
        }
        return result;
    }

    /** Runs inside a transaction that the caller commits or rolls back. */
    private Result make(UUID tenant, List<Request> changes, UUID quoteId, UUID user) {
        engine.lock(tenant);
        String status = jdbc.queryForObject("SELECT CASE WHEN t.status IN ('SUSPENDED', 'CANCELLED') THEN t.status ELSE s.status END FROM subscriptions s JOIN tenants t ON t.id = s.tenant_id WHERE s.tenant_id = ?", String.class, tenant);
        if (!List.of("PILOT", "ACTIVE", "PAST_DUE").contains(status)) throw conflict("The account is not open. Settle the balance first", "ACCOUNT_NOT_OPEN");
        LocalDate today = engine.today();
        YearMonth next = YearMonth.from(today).plusMonths(1);
        InvoiceMath.Totals before = totals(InvoiceLines.recurring(reader.forMonth(tenant, next), next, false));

        List<Step> steps = new ArrayList<>();
        for (Request c : changes) steps.add(one(tenant, c, today, quoteId, user));
        entities.flush();   // the figures below are read with SQL

        BillingState later = reader.forMonth(tenant, next);
        List<BillingLine> nextLines = InvoiceLines.recurring(later, next, false), now = InvoiceLines.owed(reader.today(tenant, today), today.plusDays(1));
        InvoiceMath.Totals after = totals(nextLines);
        long immediate = steps.stream().filter(x -> "APPLIED".equals(x.status())).count();
        if (quoteId != null) for (int i = 0; i < steps.size(); i++) {
            Step x = steps.get(i);
            Map<String, String> what = new LinkedHashMap<>();
            what.put("tier", x.tier());
            what.put("effectiveOn", x.effectiveOn());
            what.put("nextMonthExVat", after.exVat().toPlainString());
            // With several changes in one go the difference belongs to all of them; it is written once.
            events.write(tenant, x.kind(), x.moduleKey(), Actor.CUSTOMER, user, null, Map.of("nextMonthExVat", before.exVat().toPlainString()), what, i == 0 ? after.exVat().subtract(before.exVat()) : null);
        }
        return new Result(null, null, immediate == steps.size() ? "NOW" : immediate == 0 ? "LATER" : "MIXED", "ZAR", Money.of(before, null), Money.of(after, null), difference(before, after), Money.of(totals(now), reason(now)),
                nextLines.stream().map(Line::of).toList(), now.stream().map(Line::of).toList(), steps, impact(tenant, steps, today), null);
    }

    private Step one(UUID tenant, Request c, LocalDate today, UUID quoteId, UUID user) {
        if (c.kind() == null) throw bad("Say what kind of change it is", "KIND_REQUIRED");
        String key = c.kind() == Kind.CHANGE_PLAN || (c.kind() == Kind.CHANGE_PERIOD && blank(c.moduleKey())) ? InvoiceLines.PLATFORM : c.moduleKey();
        if (blank(key)) throw bad("Say which module", "MODULE_REQUIRED");
        if (jdbc.queryForObject("SELECT count(*) FROM billing_changes WHERE tenant_id = ? AND module_key = ? AND status = 'SCHEDULED'", Integer.class, tenant, key) > 0)
            throw conflict("A change to this is already waiting for the end of the period. Undo it first", "CHANGE_ALREADY_SCHEDULED");
        TierBillingFacade.Terms now = tiers.termsOn(tenant, today, today).get(key);
        String tier = null;
        LocalDate from = today;
        switch (c.kind()) {
            case ADD_MODULE -> {
                if (held(tenant, key)) throw conflict("You already have this module", "ALREADY_HAVE_MODULE");
                moduleService.activateModule(TenantId.of(tenant), key, c.discountCode(), user);
                entities.flush();
                tier = c.tier();
                if (!blank(tier)) tiers.change(tenant, key, tier, annual(c, now), today, user, "Chosen when the module was added");
            }
            case REMOVE_MODULE -> {
                if (!held(tenant, key)) throw conflict("You do not have this module", "MODULE_NOT_ACTIVE");
                moduleService.cancelModule(TenantId.of(tenant), key);
                entities.flush();
                from = jdbc.queryForObject("SELECT access_until FROM tenant_modules WHERE tenant_id = ? AND module_key = ?", Timestamp.class, tenant, key).toInstant().plusSeconds(1).atZone(BusinessTime.DEFAULT_ZONE).toLocalDate();
            }
            case CHANGE_TIER, CHANGE_PLAN -> {
                tier = c.kind() == Kind.CHANGE_PLAN ? c.plan() : c.tier();
                if (blank(tier)) throw bad("Say which tier", "TIER_REQUIRED");
                if (c.kind() == Kind.CHANGE_TIER && !held(tenant, key)) throw conflict("You do not have this module", "MODULE_NOT_ACTIVE");
                from = tiers.change(tenant, key, tier, annual(c, now), today, user, "Changed by the customer").from();
            }
            case CHANGE_PERIOD -> {
                if (now == null) throw conflict("There is no tier with a yearly price on this", "TIER_REQUIRED");
                if (blank(c.period())) throw bad("Say MONTHLY or ANNUAL", "PERIOD_INVALID");
                tier = now.tierCode();
                from = tiers.change(tenant, key, tier, annual(c, now), today, user, "Changed by the customer").from();
            }
        }
        boolean scheduled = from.isAfter(today);
        if (!scheduled && InvoiceLines.PLATFORM.equals(key)) platformTier(tenant, tier);
        UUID id = UUID.randomUUID();
        if (quoteId != null) jdbc.update("INSERT INTO billing_changes (id, tenant_id, quote_id, kind, module_key, tier_code, effective_on, status, before, created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)",
                id, tenant, quoteId, c.kind().name(), key, tier, from, scheduled ? "SCHEDULED" : "APPLIED", now == null ? null : text(Map.of("tier", now.tierCode(), "annual", now.annual())), user, Timestamp.from(clock.instant()));
        return new Step(quoteId == null ? null : id, c.kind().name(), key, tier, from.toString(), scheduled ? "SCHEDULED" : "APPLIED");
    }

    // ── Undo, and the day itself ─────────────────────────────────────────────────

    /** Until the day it starts, a scheduled change can be taken back and leaves no trace on any invoice. */
    public void undo(UUID tenant, UUID changeId, UUID user) {
        tx.executeWithoutResult(s -> {
            engine.lock(tenant);
            List<Map<String, Object>> found = jdbc.queryForList("SELECT kind, module_key, effective_on, status FROM billing_changes WHERE id = ? AND tenant_id = ?", changeId, tenant);
            if (found.isEmpty()) throw notFound();
            Map<String, Object> c = found.get(0);
            LocalDate today = engine.today();
            if (!"SCHEDULED".equals(c.get("status")) || !((java.sql.Date) c.get("effective_on")).toLocalDate().isAfter(today)) throw conflict("This change has already started", "CHANGE_ALREADY_STARTED");
            String key = (String) c.get("module_key");
            if (Kind.REMOVE_MODULE.name().equals(c.get("kind"))) {
                TenantModule m = modules.findByTenantAndKey(tenant, key).filter(x -> "CANCELLED".equals(x.getStatus()) && x.getAccessUntil() != null && x.getAccessUntil().isAfter(clock.instant()))
                        .orElseThrow(() -> conflict("This module was changed in the meantime", "CHANGE_ALREADY_STARTED"));
                m.keep();
                modules.save(m);
                entities.flush();
            }
            tiers.undoScheduled(tenant, key, today);
            jdbc.update("UPDATE billing_changes SET status = 'UNDONE', decided_at = ? WHERE id = ?", Timestamp.from(clock.instant()), changeId);
            jdbc.update("UPDATE tenants SET token_version = token_version + 1 WHERE id = ?", tenant);
            EntitlementChanges.of(tenant);
            events.write(tenant, "CHANGE_UNDONE", key, Actor.CUSTOMER, user, null, Map.of("kind", c.get("kind"), "effectiveOn", c.get("effective_on").toString()), null, null);
        });
    }

    /** Prices follow their dates by themselves; this closes the record and moves the company's usage tier. Before the monthly run. */
    @Scheduled(cron = "0 5 0 * * *", zone = "Africa/Johannesburg")
    public void scheduled() { lease.runExclusively(LEASE, Duration.ofHours(1), this::applyDue); }

    public int applyDue() {
        LocalDate today = engine.today();
        int n = 0;
        for (Map<String, Object> c : jdbc.queryForList("SELECT id, tenant_id FROM billing_changes WHERE status = 'SCHEDULED' AND effective_on <= ? ORDER BY effective_on", today)) {
            UUID tenant = (UUID) c.get("tenant_id");
            try {
                tx.executeWithoutResult(s -> {
                    engine.lock(tenant);
                    List<Map<String, Object>> still = jdbc.queryForList("SELECT kind, module_key, tier_code, effective_on FROM billing_changes WHERE id = ? AND status = 'SCHEDULED'", c.get("id"));
                    if (still.isEmpty()) return;
                    Map<String, Object> x = still.get(0);
                    if (InvoiceLines.PLATFORM.equals(x.get("module_key"))) platformTier(tenant, (String) x.get("tier_code"));
                    jdbc.update("UPDATE billing_changes SET status = 'APPLIED', decided_at = ? WHERE id = ?", Timestamp.from(clock.instant()), c.get("id"));
                    EntitlementChanges.of(tenant);
                    events.write(tenant, "CHANGE_STARTED", (String) x.get("module_key"), Actor.SYSTEM, za.co.handyflow.platform.admin.PlatformStaffFacade.SYSTEM_ID, (String) x.get("kind"), null, Map.of("effectiveOn", x.get("effective_on").toString()), null);
                });
                n++;
            } catch (RuntimeException e) {
                log.error("[BILLING] change {} could not start; it is tried again tomorrow", c.get("id"), e);
            }
        }
        return n;
    }

    public List<Map<String, Object>> waiting(UUID tenant) {
        return jdbc.queryForList("SELECT id, kind, module_key AS \"moduleKey\", tier_code AS tier, effective_on::text AS \"effectiveOn\" FROM billing_changes WHERE tenant_id = ? AND status = 'SCHEDULED' ORDER BY effective_on, module_key", tenant);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    /** usage_tier decides the limits (seats, storage), so it follows the platform tier the company pays for. */
    private void platformTier(UUID tenant, String tier) {
        if (!TIERS.contains(tier)) return;
        jdbc.update("UPDATE tenants SET usage_tier = ?, token_version = token_version + 1, updated_at = ? WHERE id = ?", tier, Timestamp.from(clock.instant()), tenant);
        EntitlementChanges.of(tenant);
    }

    private boolean held(UUID tenant, String key) {
        return jdbc.queryForObject("SELECT count(*) FROM tenant_modules WHERE tenant_id = ? AND module_key = ? AND (status = 'ACTIVE' OR (status = 'TRIAL' AND trial_ends_at > ?))",
                Integer.class, tenant, key, Timestamp.from(clock.instant())) > 0;
    }

    private static boolean annual(Request c, TierBillingFacade.Terms now) {
        if (blank(c.period())) return now != null && now.annual();
        if (!List.of("MONTHLY", "ANNUAL").contains(c.period())) throw bad("Say MONTHLY or ANNUAL", "PERIOD_INVALID");
        return "ANNUAL".equals(c.period());
    }

    private List<Impact> impact(UUID tenant, List<Step> steps, LocalDate today) {
        Step plan = steps.stream().filter(x -> InvoiceLines.PLATFORM.equals(x.moduleKey())).findFirst().orElse(null);
        if (plan == null) return steps.stream().filter(x -> x.tier() != null && !Kind.REMOVE_MODULE.name().equals(x.kind())).map(x -> usage.impact(tenant, x.moduleKey(), x.tier())).filter(java.util.Objects::nonNull).toList();
        List<Integer> limit = jdbc.queryForList(BillingStateReader.INCLUDED_SEATS_SQL, Integer.class, plan.tier(), today);
        return List.of(new Impact("SEATS", seatCount.now(tenant).billable(), limit.isEmpty() ? null : limit.get(0)));
    }

    private InvoiceMath.Totals totals(List<BillingLine> lines) { return InvoiceMath.totals(lines, reader.vatFraction()); }

    private static Money difference(InvoiceMath.Totals a, InvoiceMath.Totals b) {
        return new Money(b.exVat().subtract(a.exVat()).toPlainString(), b.vat().subtract(a.vat()).toPlainString(), b.incVat().subtract(a.incVat()).toPlainString(), null);
    }

    private static String reason(List<BillingLine> lines) {
        if (lines.isEmpty()) return null;
        String d = lines.get(0).description();
        return lines.size() == 1 ? d.substring(d.lastIndexOf(": ") + 2) : lines.size() + " items";
    }

    private static Result with(Result r, UUID quote, Instant until, String invoice) {
        return new Result(quote, until, r.effective(), r.currency(), r.current(), r.next(), r.difference(), r.chargeNow(), r.nextLines(), r.chargeLines(), r.changes(), r.impact(), invoice);
    }

    /** The money and the dates. Ids and seat counts that do not change a price may differ. */
    private String fingerprint(Result r) {
        String what = text(List.of(r.current(), r.next(), r.chargeNow(), r.chargeLines(), r.changes().stream().map(x -> x.kind() + x.moduleKey() + x.tier() + x.effectiveOn()).toList()));
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(what.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private String text(Object o) {
        try { return json.writeValueAsString(o); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    private <T> T read(String s, Class<T> type) {
        try { return json.readValue(s, type); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static HandyFlowException bad(String msg, String code) { return new HandyFlowException(msg, HttpStatus.BAD_REQUEST, code); }

    private static HandyFlowException conflict(String msg, String code) { return new HandyFlowException(msg, HttpStatus.CONFLICT, code); }

    private static HandyFlowException notFound() { return new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND"); }
}
