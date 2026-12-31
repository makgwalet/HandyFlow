package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.admin.application.internal.TierPricing.ChangeKind;
import za.co.handyflow.platform.admin.application.internal.TierPricing.Period;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Tier price book and tenant tier subscriptions for any module, and for the platform tier itself ('platform'). A tier price only reaches an
 * invoice once it has been approved; a subscription without a price keeps billing at the flat catalogue price. The billing engine reads and
 * changes tiers through {@link TierBillingFacade}.
 */
@Service
@RequiredArgsConstructor
public class ModuleTierService implements TierBillingFacade {

    /** Not modules, so there is no tenant_modules row to look for. */
    static final Set<String> PLATFORM_KEYS = Set.of("platform", "platform-seat", "platform-worker");

    private final JdbcTemplate jdbc;

    /** The price per unit above an included number. */
    public record Units(String unitName, BigDecimal unitAmount, Integer included) {}

    // ── Price book ───────────────────────────────────────────────────────────────

    public List<Map<String, Object>> tiers(String moduleKey) {
        return jdbc.queryForList("SELECT tier_code, name, sort_order, active FROM module_tiers WHERE module_key = ? ORDER BY sort_order", moduleKey);
    }

    public List<Map<String, Object>> prices(String moduleKey) {
        return jdbc.queryForList("""
            SELECT id, tier_code, billing_period, amount, unit_name, unit_amount, units_included, currency, effective_from, approved, approved_by, approved_at, created_at, note
            FROM module_tier_prices WHERE module_key = ? ORDER BY tier_code, billing_period, effective_from DESC
            """, moduleKey);
    }

    /** Records a proposed price. It is not used for billing until approved. amount null = negotiated per tenant. */
    @Transactional
    public UUID proposePrice(String moduleKey, String tierCode, Period period, BigDecimal amount,
                             LocalDate effectiveFrom, UUID adminId, String note) {
        return proposePrice(moduleKey, tierCode, period, amount, null, effectiveFrom, adminId, note);
    }

    @Transactional
    public UUID proposePrice(String moduleKey, String tierCode, Period period, BigDecimal amount, Units units,
                             LocalDate effectiveFrom, UUID adminId, String note) {
        requireTier(moduleKey, tierCode);
        if (amount != null && amount.signum() < 0) throw bad("Price cannot be negative", "PRICE_NEGATIVE");
        if (effectiveFrom == null) throw bad("An effective date is required", "PRICE_DATE_REQUIRED");
        if (units != null && units.unitAmount() != null && (units.unitAmount().signum() < 0 || units.unitName() == null || units.unitName().isBlank()))
            throw bad("A price per unit needs the name of the unit and cannot be negative", "PRICE_UNIT_INVALID");
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                INSERT INTO module_tier_prices (id, module_key, tier_code, billing_period, amount, unit_name, unit_amount, units_included, effective_from, created_by, note)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, moduleKey, tierCode, period.name(), amount, units == null ? null : units.unitName(), units == null ? null : units.unitAmount(),
                    units == null ? null : units.included(), effectiveFrom, adminId, trim(note));
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw bad("A price for this tier and period already starts on that date", "PRICE_EXISTS");
        }
        return id;
    }

    @Transactional
    public void approvePrice(UUID priceId, UUID adminId) {
        if (adminId == null) throw bad("The approving administrator could not be identified", "APPROVER_UNKNOWN");
        // No exception for a platform with one owner. The database refuses it too (ck_tier_price_two_people).
        if (jdbc.queryForList("SELECT created_by FROM module_tier_prices WHERE id = ? AND approved = FALSE", UUID.class, priceId).contains(adminId))
            throw new HandyFlowException("Someone else must approve a price that you proposed.", HttpStatus.FORBIDDEN, "SECOND_PERSON");
        int n = jdbc.update("""
            UPDATE module_tier_prices SET approved = TRUE, approved_by = ?, approved_at = now()
            WHERE id = ? AND approved = FALSE
            """, adminId, priceId);
        if (n == 0) throw bad("Price not found or already approved", "PRICE_NOT_PENDING");
    }

    /** An approved price is history; only an unapproved proposal can be withdrawn. */
    @Transactional
    public void withdrawPrice(UUID priceId) {
        int n = jdbc.update("DELETE FROM module_tier_prices WHERE id = ? AND approved = FALSE", priceId);
        if (n == 0) throw bad("Only an unapproved price can be withdrawn", "PRICE_APPROVED");
    }

    // ── Tenant subscriptions ─────────────────────────────────────────────────────

    public List<Map<String, Object>> history(UUID tenantId, String moduleKey) {
        return jdbc.queryForList("""
            SELECT s.id, s.tier_code, t.name AS tier_name, s.billing_period, s.effective_from, s.effective_to, s.price_snapshot,
                   s.unit_name, s.unit_amount, s.units_included, s.quantity, s.negotiated, s.change_kind, s.proration_amount, s.proration_invoiced, s.cancelled, s.created_at, s.note
            FROM tenant_module_subscriptions s JOIN module_tiers t ON t.module_key = s.module_key AND t.tier_code = s.tier_code
            WHERE s.tenant_id = ? AND s.module_key = ? ORDER BY s.effective_from DESC, s.created_at DESC
            """, tenantId, moduleKey);
    }

    /**
     * Puts a tenant on a tier from a date. Upgrades start on the requested date and bill a prorated difference once.
     * Downgrades and a change between monthly and yearly start when the current period ends. With no approved price (and no negotiated amount) the
     * tier is recorded but unpriced, and the module keeps billing at the flat catalogue price.
     */
    @Transactional
    public Map<String, Object> assign(UUID tenantId, String moduleKey, String tierCode, Period period,
                                      LocalDate requestedFrom, BigDecimal negotiatedAmount, UUID adminId, String note) {
        return assign(tenantId, moduleKey, tierCode, period, requestedFrom, negotiatedAmount, null, null, adminId, note);
    }

    @Transactional
    public Map<String, Object> assign(UUID tenantId, String moduleKey, String tierCode, Period period, LocalDate requestedFrom, BigDecimal negotiatedAmount,
                                      Units negotiatedUnits, Integer quantity, UUID adminId, String note) {
        if (requestedFrom == null) throw bad("An effective date is required", "DATE_REQUIRED");
        if (negotiatedAmount != null && negotiatedAmount.signum() < 0) throw bad("Price cannot be negative", "PRICE_NEGATIVE");
        if (quantity != null && quantity < 0) throw bad("The number of units cannot be negative", "QUANTITY_NEGATIVE");
        if (!PLATFORM_KEYS.contains(moduleKey)) {
            Integer active = jdbc.queryForObject("""
                SELECT count(*) FROM tenant_modules WHERE tenant_id = ? AND module_key = ? AND status IN ('ACTIVE','TRIAL')
                """, Integer.class, tenantId, moduleKey);
            if (active == null || active == 0) throw bad("The tenant does not have this module active", "MODULE_NOT_ACTIVE");
        }
        Draft d = draft(tenantId, moduleKey, tierCode, period, requestedFrom, negotiatedAmount, negotiatedUnits, quantity);
        UUID id = save(tenantId, moduleKey, d, adminId, note);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("change", d.kind().name());
        out.put("effectiveFrom", d.from());
        out.put("priced", d.base() != null);
        out.put("price", d.base() == null ? null : d.amount());
        out.put("prorationAmount", d.owed().signum() == 0 ? null : d.owed());
        if (d.base() == null) out.put("warning", "No approved price for this tier yet. The module keeps billing at the flat catalogue price.");
        return out;
    }

    /** A tier change worked out in full, before anything is written. */
    private record Draft(ChangeKind kind, String tierCode, Period period, LocalDate from, UUID replaces, UUID priceId, boolean negotiated, BigDecimal base, Units units,
                         Integer quantity, BigDecimal owed, LocalDate periodStart, LocalDate periodEnd, boolean firstDay) {
        BigDecimal amount() { return base == null ? BigDecimal.ZERO : total(base, units, quantity); }
    }

    private Draft draft(UUID tenantId, String moduleKey, String tierCode, Period period, LocalDate requested, BigDecimal negotiatedAmount, Units negotiatedUnits,
                        Integer quantity) {
        int newSort = requireTier(moduleKey, tierCode);
        Map<String, Object> current = openRow(tenantId, moduleKey);
        Integer currentSort = current == null ? null : sortOf(moduleKey, (String) current.get("tier_code"));
        LocalDate currentStart = current == null ? null : date(current, "effective_from");
        Period currentPeriod = current == null ? null : Period.valueOf((String) current.get("billing_period"));
        LocalDate anchor = current == null ? requested : currentPeriod == Period.ANNUAL ? originOf(tenantId, moduleKey, currentPeriod, currentStart) : currentStart;
        Integer units = quantity != null || current == null ? quantity : (Integer) current.get("quantity");

        ChangeKind kind = TierPricing.classify(currentSort, newSort);
        if (kind == ChangeKind.SAME_TIER && currentPeriod == period && negotiatedAmount == null && negotiatedUnits == null && Objects.equals(units, current.get("quantity")))
            throw bad("The tenant is already on this tier", "ALREADY_ON_TIER");
        LocalDate from = requested;
        if (current != null) {
            LocalDate end = TierPricing.periodEnd(currentPeriod, anchor, requested);
            if (currentPeriod != period) {
                // The money for the running period is already charged one way; changing the way waits until it ends.
                if (kind == ChangeKind.UPGRADE) throw bad("Upgrade first, then change between monthly and yearly", "CHANGE_ONE_AT_A_TIME");
                from = end;
            } else from = TierPricing.changeEffective(kind, requested, end);
            if (!from.isAfter(currentStart)) throw bad("The change must start after the current subscription began", "DATE_TOO_EARLY");
        }

        UUID priceId = null;
        boolean negotiated = negotiatedAmount != null || negotiatedUnits != null;
        BigDecimal base = negotiatedAmount;
        Units unitPrice = negotiatedUnits;
        Map<String, Object> book = approvedPrice(moduleKey, tierCode, period, from);
        if (book != null) {
            if (base == null) base = (BigDecimal) book.get("amount");
            if (unitPrice == null && book.get("unit_amount") != null)
                unitPrice = new Units((String) book.get("unit_name"), (BigDecimal) book.get("unit_amount"), (Integer) book.get("units_included"));
            if (!negotiated && base != null) priceId = (UUID) book.get("id");
        }

        LocalDate anchorAfter = period == currentPeriod ? anchor : from;
        LocalDate start = TierPricing.periodStart(period, anchorAfter, from), end = TierPricing.periodEnd(period, anchorAfter, from);
        boolean firstDay = startedOn(tenantId, moduleKey, from);
        BigDecimal owed = base == null || firstDay || !paying(tenantId) ? BigDecimal.ZERO
                : owedNow(tenantId, moduleKey, kind, period, current, total(base, unitPrice, units), from, start, end);
        return new Draft(kind, tierCode, period, from, current == null ? null : (UUID) current.get("id"), priceId, negotiated, base, unitPrice, units, owed, start, end, firstDay);
    }

    /**
     * The one-off charge for a change during a period: the higher price less the old one, for the days left. A change on the 1st, before that
     * month's invoice exists, owes nothing: the invoice itself uses the new price.
     */
    private BigDecimal owedNow(UUID tenantId, String moduleKey, ChangeKind kind, Period period, Map<String, Object> current, BigDecimal amount, LocalDate from, LocalDate start, LocalDate end) {
        if (from.getDayOfMonth() == 1 && !monthInvoiced(tenantId, from)) return BigDecimal.ZERO;
        if (kind == ChangeKind.DOWNGRADE) return BigDecimal.ZERO;
        if (current == null) {
            BigDecimal flat = PLATFORM_KEYS.contains(moduleKey) ? BigDecimal.ZERO : flatPrice(tenantId, moduleKey, from);
            if (period == Period.MONTHLY) return TierPricing.prorateUpgrade(flat, amount, from, start, end);
            // A first yearly price is charged in full, less the days of this month already paid at the monthly price.
            LocalDate month = from.withDayOfMonth(1);
            return amount.subtract(TierPricing.prorateUpgrade(BigDecimal.ZERO, flat, from, month, month.plusMonths(1))).max(BigDecimal.ZERO);
        }
        if (Period.valueOf((String) current.get("billing_period")) != period) return BigDecimal.ZERO;
        BigDecimal was = current.get("price_snapshot") == null ? flatPrice(tenantId, moduleKey, from) : total(current);
        return TierPricing.prorateUpgrade(was, amount, from, start, end);
    }

    private UUID save(UUID tenantId, String moduleKey, Draft d, UUID by, String note) {
        if (d.replaces() != null) jdbc.update("UPDATE tenant_module_subscriptions SET effective_to = ? WHERE id = ?", d.from(), d.replaces());
        UUID id = UUID.randomUUID();
        Units u = d.units();
        jdbc.update("""
            INSERT INTO tenant_module_subscriptions
              (id, tenant_id, module_key, tier_code, billing_period, effective_from, price_id, price_snapshot, unit_name, unit_amount, units_included, quantity, negotiated,
               change_kind, proration_amount, created_by, note)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, id, tenantId, moduleKey, d.tierCode(), d.period().name(), d.from(), d.priceId(), d.base(), u == null ? null : u.unitName(), u == null ? null : u.unitAmount(),
                u == null ? null : u.included(), d.quantity(), d.negotiated(), d.kind().name(), d.owed().signum() == 0 ? null : d.owed(), by, trim(note));
        // The module itself starts on this day and its days are not charged yet: they are charged at the tier's price, not at the flat one plus a difference.
        if (d.firstDay() && d.base() != null) jdbc.update("""
            UPDATE billing_unbilled_periods SET full_amount = ?, tier_code = ?, period_from = ?, period_to = ? WHERE tenant_id = ? AND module_key = ? AND from_date = ? AND invoice_id IS NULL
            """, d.amount(), d.tierCode(), d.periodStart(), d.periodEnd(), tenantId, moduleKey, d.from());
        EntitlementChanges.of(tenantId);
        return id;
    }

    /** Ends the tenant's subscription on a date (cancellation or expiry); billing falls back to the catalogue price rule. */
    @Transactional
    public void cancel(UUID tenantId, String moduleKey, LocalDate endDate, UUID adminId, String note) {
        Map<String, Object> current = openRow(tenantId, moduleKey);
        if (current == null) throw bad("The tenant has no open subscription for this module", "NO_SUBSCRIPTION");
        LocalDate start = ((java.sql.Date) current.get("effective_from")).toLocalDate();
        if (endDate == null || !endDate.isAfter(start)) throw bad("The end date must be after the subscription start", "DATE_TOO_EARLY");
        jdbc.update("UPDATE tenant_module_subscriptions SET effective_to = ?, cancelled = TRUE, note = COALESCE(?, note) WHERE id = ?",
                endDate, trim(note), current.get("id"));
        EntitlementChanges.of(tenantId);
    }

    // ── Used by the billing engine ───────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public Map<String, Terms> termsOn(UUID tenantId, LocalDate on, LocalDate yearsAsOf) {
        Map<String, Terms> out = new LinkedHashMap<>();
        for (Map<String, Object> r : jdbc.queryForList("""
            SELECT s.id, s.module_key, s.tier_code, t.name AS tier_name, s.billing_period, s.effective_from, s.price_snapshot, s.unit_name, s.unit_amount, s.units_included, s.quantity
            FROM tenant_module_subscriptions s JOIN module_tiers t ON t.module_key = s.module_key AND t.tier_code = s.tier_code
            WHERE s.tenant_id = ? AND s.price_snapshot IS NOT NULL AND s.effective_from <= ?
              AND (s.effective_to IS NULL OR s.effective_to > ?)
            ORDER BY s.effective_from
            """, tenantId, on, on)) {
            String key = (String) r.get("module_key");
            Period period = Period.valueOf((String) r.get("billing_period"));
            LocalDate start = date(r, "effective_from");
            // A yearly price runs on the anniversary of the first yearly row, not of each tier change.
            LocalDate origin = period == Period.ANNUAL ? originOf(tenantId, key, period, start) : start;
            LocalDate asOf = period == Period.ANNUAL ? yearsAsOf : on;
            LocalDate from = TierPricing.periodStart(period, origin, asOf);
            out.put(key, new Terms((UUID) r.get("id"), key, (String) r.get("tier_code"), (String) r.get("tier_name"), period == Period.ANNUAL, total(r), (String) r.get("unit_name"),
                    (BigDecimal) r.get("unit_amount"), (Integer) r.get("units_included"), (Integer) r.get("quantity"), from, TierPricing.periodEnd(period, origin, asOf), from.equals(origin)));
        }
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Owed> owed(UUID tenantId) {
        List<Owed> out = new ArrayList<>();
        for (Map<String, Object> r : jdbc.queryForList("""
            SELECT s.id, s.module_key, t.name AS tier_name, s.billing_period, s.effective_from, s.proration_amount
            FROM tenant_module_subscriptions s JOIN module_tiers t ON t.module_key = s.module_key AND t.tier_code = s.tier_code
            WHERE s.tenant_id = ? AND s.proration_amount IS NOT NULL AND s.proration_invoiced = FALSE ORDER BY s.effective_from, s.module_key
            """, tenantId)) {
            Period period = Period.valueOf((String) r.get("billing_period"));
            LocalDate from = date(r, "effective_from"), origin = period == Period.ANNUAL ? originOf(tenantId, (String) r.get("module_key"), period, from) : from;
            out.add(new Owed((UUID) r.get("id"), (String) r.get("module_key"), (String) r.get("tier_name"), (BigDecimal) r.get("proration_amount"), from,
                    TierPricing.periodStart(period, origin, from), TierPricing.periodEnd(period, origin, from)));
        }
        return out;
    }

    @Override
    @Transactional
    public void markCharged(Collection<UUID> subscriptionIds) { charged(subscriptionIds, true); }

    @Override
    @Transactional
    public void markNotCharged(Collection<UUID> subscriptionIds) { charged(subscriptionIds, false); }

    private void charged(Collection<UUID> ids, boolean invoiced) {
        for (UUID id : ids) jdbc.update("UPDATE tenant_module_subscriptions SET proration_invoiced = ? WHERE id = ?", invoiced, id);
        // No EntitlementChanges: whether something was invoiced does not change what the company may use.
    }

    @Override
    @Transactional(readOnly = true)
    public List<Offer> offers(LocalDate on) {
        return jdbc.query("""
            SELECT t.module_key, t.tier_code, t.name, m.amount AS monthly, y.amount AS annual, m.unit_name, m.unit_amount, m.units_included
              FROM module_tiers t
              LEFT JOIN LATERAL (SELECT amount, unit_name, unit_amount, units_included FROM module_tier_prices p WHERE p.module_key = t.module_key AND p.tier_code = t.tier_code
                                    AND p.billing_period = 'MONTHLY' AND p.approved AND p.effective_from <= ? ORDER BY p.effective_from DESC LIMIT 1) m ON TRUE
              LEFT JOIN LATERAL (SELECT amount FROM module_tier_prices p WHERE p.module_key = t.module_key AND p.tier_code = t.tier_code
                                    AND p.billing_period = 'ANNUAL' AND p.approved AND p.effective_from <= ? ORDER BY p.effective_from DESC LIMIT 1) y ON TRUE
             WHERE t.active ORDER BY t.module_key, t.sort_order
            """, (rs, i) -> new Offer(rs.getString("module_key"), rs.getString("tier_code"), rs.getString("name"), rs.getBigDecimal("monthly"), rs.getBigDecimal("annual"),
                rs.getString("unit_name"), rs.getBigDecimal("unit_amount"), rs.getObject("units_included", Integer.class)), on, on);
    }

    @Override
    @Transactional(readOnly = true)
    public UnitPrice unitPrice(UUID tenantId, String addOnKey, String tierCode, LocalDate on) {
        Terms own = termsOn(tenantId, on, on).get(addOnKey);
        if (own != null && own.unitAmount() != null) return new UnitPrice(own.unitAmount(), own.unitsIncluded());
        if (tierCode == null) return null;
        Map<String, Object> book = approvedPrice(addOnKey, tierCode, Period.MONTHLY, on);
        return book == null || book.get("unit_amount") == null ? null : new UnitPrice((BigDecimal) book.get("unit_amount"), (Integer) book.get("units_included"));
    }

    @Override
    @Transactional
    public Change change(UUID tenantId, String moduleKey, String tierCode, boolean annual, LocalDate today, UUID by, String note) {
        Draft d = draft(tenantId, moduleKey, tierCode, annual ? Period.ANNUAL : Period.MONTHLY, today, null, null, null);
        if (d.base() == null) throw new HandyFlowException("This tier is arranged with HandyFlow. Please contact us to move to it.", HttpStatus.CONFLICT, "TIER_NOT_ON_SALE");
        save(tenantId, moduleKey, d, by, note);
        return new Change(d.kind().name(), d.from());
    }

    @Override
    @Transactional
    public void moduleStarted(UUID tenantId, String moduleKey, LocalDate today) {
        if (!paying(tenantId)) return;
        Terms t = termsOn(tenantId, today, today).get(moduleKey);
        if (t != null && t.annual()) return;   // the year is paid
        BigDecimal full = t == null ? flatPrice(tenantId, moduleKey, today) : t.amount();
        if (full.signum() <= 0) return;
        Integer charged = jdbc.queryForObject("""
            SELECT (SELECT count(*) FROM billing_invoice_lines l JOIN billing_invoices i ON i.id = l.invoice_id
                     WHERE i.tenant_id = ? AND i.status <> 'VOID' AND l.module_key = ? AND l.kind IN ('MODULE', 'PRORATION') AND l.period_from <= ? AND l.period_to > ?)
                 + (SELECT count(*) FROM billing_unbilled_periods WHERE tenant_id = ? AND module_key = ? AND invoice_id IS NULL AND from_date <= ? AND period_to > ?)
            """, Integer.class, tenantId, moduleKey, today, today, tenantId, moduleKey, today, today);
        if (charged != null && charged > 0) return;
        LocalDate month = today.withDayOfMonth(1);
        jdbc.update("INSERT INTO billing_unbilled_periods (tenant_id, module_key, from_date, period_from, period_to, full_amount, tier_code) VALUES (?, ?, ?, ?, ?, ?, ?)",
                tenantId, moduleKey, today, month, month.plusMonths(1), full, t == null ? null : t.tierCode());
    }

    @Override
    @Transactional(readOnly = true)
    public LocalDate paidUntil(UUID tenantId, String moduleKey, LocalDate today) {
        Terms t = termsOn(tenantId, today, today).get(moduleKey);
        return t == null ? today.withDayOfMonth(1).plusMonths(1) : t.periodEnd();
    }

    @Override
    @Transactional
    public void end(UUID tenantId, String moduleKey, LocalDate endDate, String note) {
        jdbc.update("""
            UPDATE tenant_module_subscriptions SET effective_to = ?, cancelled = TRUE, note = COALESCE(?, note)
            WHERE tenant_id = ? AND module_key = ? AND effective_to IS NULL AND effective_from < ?
            """, endDate, trim(note), tenantId, moduleKey, endDate);
        // Its price is no longer wanted from this day on: what was agreed for later never starts.
        jdbc.update("DELETE FROM tenant_module_subscriptions WHERE tenant_id = ? AND module_key = ? AND effective_from >= ?", tenantId, moduleKey, endDate);
        EntitlementChanges.of(tenantId);
    }

    @Override
    @Transactional
    public void undoScheduled(UUID tenantId, String moduleKey, LocalDate today) {
        jdbc.update("DELETE FROM tenant_module_subscriptions WHERE tenant_id = ? AND module_key = ? AND effective_from > ?", tenantId, moduleKey, today);
        jdbc.update("UPDATE tenant_module_subscriptions SET effective_to = NULL, cancelled = FALSE WHERE tenant_id = ? AND module_key = ? AND effective_to > ? AND effective_from <= ?",
                tenantId, moduleKey, today, today);
        EntitlementChanges.of(tenantId);
    }

    // ── helpers ──────────────────────────────────────────────────────────────────

    private LocalDate originOf(UUID tenantId, String moduleKey, Period period, LocalDate fallback) {
        // Walk back through consecutive annual rows to find where the current annual run began.
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT billing_period, effective_from FROM tenant_module_subscriptions
            WHERE tenant_id = ? AND module_key = ? AND price_snapshot IS NOT NULL AND cancelled = FALSE AND effective_from <= ?
            ORDER BY effective_from DESC
            """, tenantId, moduleKey, fallback);
        LocalDate origin = fallback;
        for (Map<String, Object> r : rows) {
            if (!period.name().equals(r.get("billing_period"))) break;
            origin = ((java.sql.Date) r.get("effective_from")).toLocalDate();
        }
        return origin;
    }

    /** The approved price in effect on a day, latest first; null when none is approved. */
    private Map<String, Object> approvedPrice(String moduleKey, String tier, Period period, LocalDate on) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT id, amount, unit_name, unit_amount, units_included FROM module_tier_prices
            WHERE module_key = ? AND tier_code = ? AND billing_period = ? AND approved AND effective_from <= ? ORDER BY effective_from DESC LIMIT 1
            """, moduleKey, tier, period.name(), on);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** Trials, suspended and cancelled companies are not charged, so nothing builds up for them either. */
    private boolean paying(UUID tenantId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM subscriptions WHERE tenant_id = ? AND status IN ('ACTIVE', 'PAST_DUE')", Integer.class, tenantId);
        return n != null && n > 0;
    }

    private boolean startedOn(UUID tenantId, String moduleKey, LocalDate day) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM billing_unbilled_periods WHERE tenant_id = ? AND module_key = ? AND from_date = ? AND invoice_id IS NULL",
                Integer.class, tenantId, moduleKey, day);
        return n != null && n > 0;
    }

    private boolean monthInvoiced(UUID tenantId, LocalDate day) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM billing_invoices WHERE tenant_id = ? AND kind = 'MONTHLY' AND status <> 'VOID' AND period_start = ?",
                Integer.class, tenantId, day.withDayOfMonth(1));
        return n != null && n > 0;
    }

    /** The catalogue price, or the lower one that this company kept (V1546). */
    private BigDecimal flatPrice(UUID tenantId, String moduleKey, LocalDate on) {
        List<BigDecimal> p = jdbc.queryForList("SELECT hf_module_price(?, key, ?) FROM module_catalogue WHERE key = ?", BigDecimal.class, tenantId, java.sql.Date.valueOf(on), moduleKey);
        return p.isEmpty() || p.get(0) == null ? BigDecimal.ZERO : p.get(0);
    }

    private static BigDecimal total(Map<String, Object> row) {
        return total((BigDecimal) row.get("price_snapshot"), new Units(null, (BigDecimal) row.get("unit_amount"), (Integer) row.get("units_included")), (Integer) row.get("quantity"));
    }

    private static BigDecimal total(BigDecimal base, Units units, Integer quantity) {
        return TierPricing.withUnits(base, units == null ? null : units.unitAmount(), units == null ? null : units.included(), quantity);
    }

    private static LocalDate date(Map<String, Object> row, String column) { return ((java.sql.Date) row.get(column)).toLocalDate(); }

    /** The tier code the tenant is on today for the module, or null when none is assigned (a cancelled one still counts until its end date). */
    public String currentTierCode(UUID tenantId, String moduleKey) {
        List<String> r = jdbc.query("""
            SELECT tier_code FROM tenant_module_subscriptions
            WHERE tenant_id = ? AND module_key = ? AND effective_from <= CURRENT_DATE
              AND (effective_to IS NULL OR effective_to > CURRENT_DATE)
            ORDER BY effective_from DESC LIMIT 1""", (rs, i) -> rs.getString(1), tenantId, moduleKey);
        return r.isEmpty() ? null : r.get(0);
    }

    private Map<String, Object> openRow(UUID tenantId, String moduleKey) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT id, tier_code, billing_period, effective_from, price_snapshot, unit_amount, units_included, quantity FROM tenant_module_subscriptions
            WHERE tenant_id = ? AND module_key = ? AND effective_to IS NULL ORDER BY effective_from DESC LIMIT 1
            """, tenantId, moduleKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private int requireTier(String moduleKey, String tierCode) {
        List<Integer> r = jdbc.query("SELECT sort_order FROM module_tiers WHERE module_key = ? AND tier_code = ? AND active",
                (rs, i) -> rs.getInt(1), moduleKey, tierCode);
        if (r.isEmpty()) throw bad("Unknown tier for this module", "TIER_UNKNOWN");
        return r.get(0);
    }

    private int sortOf(String moduleKey, String tierCode) {
        Integer s = jdbc.queryForObject("SELECT sort_order FROM module_tiers WHERE module_key = ? AND tier_code = ?",
                Integer.class, moduleKey, tierCode);
        return s == null ? 0 : s;
    }

    private static String trim(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > 300 ? t.substring(0, 300) : t;
    }

    private static HandyFlowException bad(String msg, String code) {
        return new HandyFlowException(msg, HttpStatus.BAD_REQUEST, code);
    }
}
