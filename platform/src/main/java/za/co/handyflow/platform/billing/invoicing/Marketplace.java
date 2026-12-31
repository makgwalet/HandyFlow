package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.billing.application.internal.ModuleImpact;
import za.co.handyflow.platform.billing.application.internal.ModuleService;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Money;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** How one company stands with every module. Names, texts and list prices are in {@link SubscriptionCatalogue}. */
@Service
@RequiredArgsConstructor
public class Marketplace {

    /** SETUP: the company has it, but nothing was entered yet. INCLUDED: free or always there. */
    public enum State { SUBSCRIBED, ON_TRIAL, AVAILABLE, HIGHER_TIER, SETUP, CANCELLED, INCLUDED }

    /**
     * @param charged     false for a module that came with the company's old plan
     * @param price       what this company pays for it, or would pay after the trial, its discount taken off; null when it does not have it
     * @param yearly      true when the price is for a year @param trialEndsAt set while it is on trial, whatever the state
     * @param renewsOn    first day of the next period that is charged; null on trial, or when it is not charged or has been cancelled
     * @param endsAt      set for a cancelled module: when access ends or ended @param open true when it can still be used
     * @param changeId    the change that is waiting, to undo it @param trialUsed no free trial any more
     * @param people      people whose role holds rights in the module @param offered false when it cannot be added at the moment; whoever has it keeps it
     * @param nextPrice   the price after an announced change, its discount taken off, from {@code nextPriceFrom}; null when nothing was announced
     */
    public record Entry(String key, State state, boolean charged, String tier, String tierName, Money price, boolean yearly, String discount, String renewsOn, Instant since, Instant trialEndsAt, Instant endsAt, boolean open,
                        UUID changeId, boolean trialUsed, int people, boolean offered, Money nextPrice, String nextPriceFrom) {}

    /** Never switched on by itself. @param because a module the company has */
    public record Suggestion(String key, String because, String reason) {}

    /** @param notOffered names and texts of modules that this company has or had and that are not in the price list */
    public record View(List<Entry> modules, List<Suggestion> suggestions, List<SubscriptionCatalogue.Module> notOffered) {}

    static final int MOST_SUGGESTIONS = 3;

    static final String SQL = """
            SELECT c.key, c.kind, c.min_platform_tier, t.status, t.trial_ends_at, t.access_until, t.activated_at, COALESCE(t.legacy_access, FALSE) AS legacy_access, (c.active AND c.is_active) AS offered
              FROM module_catalogue c LEFT JOIN tenant_modules t ON t.module_key = c.key AND t.tenant_id = ?
             WHERE (c.active AND c.is_active) OR t.id IS NOT NULL ORDER BY c.sort_order, c.name
            """;

    static final String SUGGESTIONS_SQL = """
            SELECT l.module_key, l.other_key, l.reason FROM module_links l JOIN module_catalogue o ON o.key = l.other_key JOIN module_catalogue m ON m.key = l.module_key
             WHERE l.reason IS NOT NULL ORDER BY (o.kind = 'SOLD') DESC, m.sort_order, l.other_key
            """;

    private final JdbcTemplate jdbc;
    private final BillingStateReader reader;
    private final TierBillingFacade tiers;
    private final ChangeService changes;
    private final ModuleImpact impact;
    private final InvoiceEngine engine;
    private final Clock clock;
    private final SubscriptionCatalogue catalogue;

    private record Row(String key, String kind, String minTier, String status, Instant trialEndsAt, Instant accessUntil, Instant since, boolean legacy, boolean offered) {}

    /** Not in a transaction, see {@link ModuleImpact}. */
    public View of(UUID tenant) {
        Instant now = clock.instant();
        LocalDate today = engine.today();
        String platformTier = jdbc.queryForObject("SELECT usage_tier FROM tenants WHERE id = ?", String.class, tenant);
        Map<String, BillingLine> lines = new HashMap<>();
        for (BillingLine l : InvoiceLines.recurring(BillingOverview.kept(reader.today(tenant, today)), YearMonth.from(today).plusMonths(1), true)) if (l.moduleKey() != null) lines.put(l.moduleKey(), l);
        Map<String, TierBillingFacade.Terms> terms = tiers.termsOn(tenant, today, today);
        Map<String, UUID> waiting = new HashMap<>();
        for (Map<String, Object> c : changes.waiting(tenant)) waiting.put((String) c.get("moduleKey"), (UUID) c.get("id"));
        Map<String, Integer> people = impact.people(tenant);

        Map<String, PriceChange> announced = announced(tenant, today);

        List<Entry> out = new ArrayList<>();
        Set<String> has = new HashSet<>(), free = new HashSet<>();
        for (Row r : jdbc.query(SQL, (rs, i) -> new Row(rs.getString("key"), rs.getString("kind"), rs.getString("min_platform_tier"), rs.getString("status"), instant(rs.getTimestamp("trial_ends_at")),
                instant(rs.getTimestamp("access_until")), instant(rs.getTimestamp("activated_at")), rs.getBoolean("legacy_access"), rs.getBoolean("offered")), tenant)) {
            boolean trial = "TRIAL".equals(r.status()) && r.trialEndsAt() != null && r.trialEndsAt().isAfter(now), held = "ACTIVE".equals(r.status()) || trial || r.legacy();
            State state = !"SOLD".equals(r.kind()) ? State.INCLUDED
                    : held ? (impact.started(tenant, r.key()).orElse(true) ? (trial ? State.ON_TRIAL : State.SUBSCRIBED) : State.SETUP)
                    : r.status() != null ? State.CANCELLED
                    : ModuleService.tierTooLow(platformTier, r.minTier()) ? State.HIGHER_TIER : State.AVAILABLE;
            if (held || state == State.INCLUDED) has.add(r.key());
            else if (state == State.AVAILABLE) free.add(r.key());
            BillingLine line = held ? lines.get(r.key()) : null;
            TierBillingFacade.Terms t = held ? terms.get(r.key()) : null;
            PriceChange change = held && t == null ? announced.get(r.key()) : null;
            Instant ends = state != State.CANCELLED ? null : r.accessUntil() != null ? r.accessUntil() : r.trialEndsAt();
            out.add(new Entry(r.key(), state, held && ("ACTIVE".equals(r.status()) || trial), t == null ? null : t.tierCode(), t == null ? null : t.tierName(),
                    line == null ? null : Money.of(InvoiceMath.totals(line.net(), reader.vatFraction()), null), line != null && line.every() == BillingLine.Every.YEAR, line == null ? null : line.discountSource(),
                    line == null || trial ? null : (t != null ? t.periodEnd() : today.withDayOfMonth(1).plusMonths(1)).toString(),
                    held ? r.since() : null, trial ? r.trialEndsAt() : null, ends, held || state == State.INCLUDED || (ends != null && ends.isAfter(now)), waiting.get(r.key()),
                    r.status() != null && !"LEGACY".equals(r.status()), people.getOrDefault(r.key(), 0), r.offered(), change == null ? null : change.price(), change == null ? null : change.from()));
        }
        return new View(out, suggestions(has, free), catalogue.notOffered(out.stream().filter(e -> !e.offered()).map(Entry::key).toList()));
    }

    private record PriceChange(Money price, String from) {}

    /** Price changes that this company was told about (V1546), as its invoice of that month will show them. */
    private Map<String, PriceChange> announced(UUID tenant, LocalDate today) {
        Map<String, PriceChange> out = new HashMap<>();
        jdbc.query("SELECT module_key, until_date FROM module_price_holds WHERE tenant_id = ? AND ended = 'NOTICE' AND until_date > ?", (rs, i) -> Map.entry(rs.getString(1), rs.getObject(2, LocalDate.class)), tenant, today)
                .forEach(e -> InvoiceLines.recurring(reader.forMonth(tenant, YearMonth.from(e.getValue())), YearMonth.from(e.getValue()), true).stream().filter(l -> e.getKey().equals(l.moduleKey())).findFirst()
                        .ifPresent(l -> out.put(e.getKey(), new PriceChange(Money.of(InvoiceMath.totals(l.net(), reader.vatFraction()), null), e.getValue().toString()))));
        return out;
    }

    private List<Suggestion> suggestions(Set<String> has, Set<String> free) {
        Map<String, Suggestion> out = new java.util.LinkedHashMap<>();
        for (Suggestion s : jdbc.query(SUGGESTIONS_SQL, (rs, i) -> new Suggestion(rs.getString(1), rs.getString(2), rs.getString(3))))
            if (out.size() < MOST_SUGGESTIONS && free.contains(s.key()) && has.contains(s.because())) out.putIfAbsent(s.key(), s);
        return List.copyOf(out.values());
    }

    private static Instant instant(Timestamp t) { return t == null ? null : t.toInstant(); }
}
