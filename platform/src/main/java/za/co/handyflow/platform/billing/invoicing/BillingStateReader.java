package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.admin.DiscountFacade;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.billing.ModuleRules;
import za.co.handyflow.platform.billing.invoicing.BillingState.Counted;
import za.co.handyflow.platform.billing.invoicing.BillingState.Held;
import za.co.handyflow.platform.billing.invoicing.BillingState.Started;
import za.co.handyflow.platform.billing.invoicing.BillingState.TierDelta;
import za.co.handyflow.platform.billing.invoicing.BillingState.Units;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.SeatCount;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** Reads one company's {@link BillingState}. Always for the tenant id it is given. */
@Component
@RequiredArgsConstructor
class BillingStateReader {

    static final String SEAT = "platform-seat", WORKER = "platform-worker";

    /** With the price this company has: a held one goes before a higher catalogue price (V1546). A LEGACY module (V1523) is not here: it is not charged for. */
    static final String MODULES_SQL = """
            SELECT tm.module_key, mc.name, hf_module_price(tm.tenant_id, tm.module_key, ?) AS monthly_price, tm.status, tm.activated_at, tm.discount_pct, tm.discount_source
              FROM tenant_modules tm JOIN module_catalogue mc ON mc.key = tm.module_key
             WHERE tm.tenant_id = ? AND (tm.status = 'ACTIVE' OR (tm.status = 'TRIAL' AND tm.trial_ends_at > ?))
             ORDER BY mc.sort_order, tm.module_key
            """;

    static final String STARTED_SQL = """
            SELECT u.id, u.module_key, mc.name, t.name AS tier_name, u.tier_code, u.full_amount, u.from_date, u.period_from, u.period_to, tm.discount_pct, tm.discount_source
              FROM billing_unbilled_periods u JOIN module_catalogue mc ON mc.key = u.module_key
              LEFT JOIN module_tiers t ON t.module_key = u.module_key AND t.tier_code = u.tier_code
              LEFT JOIN tenant_modules tm ON tm.tenant_id = u.tenant_id AND tm.module_key = u.module_key
             WHERE u.tenant_id = ? AND u.invoice_id IS NULL ORDER BY u.from_date, u.module_key
            """;

    static final String INCLUDED_SEATS_SQL = """
            SELECT limit_value FROM usage_limits WHERE tier = ? AND metric = 'SEATS' AND effective_from <= ? ORDER BY version DESC LIMIT 1
            """;

    private final JdbcTemplate jdbc;
    private final TierBillingFacade tiers;
    private final DiscountFacade discounts;
    private final VatRateProvider vat;
    private final PlatformSeats seatCount;
    private final UsageCounting counting;

    /** For a month's invoice: the prices in effect on the 1st. */
    BillingState forMonth(UUID tenant, YearMonth month) { return read(tenant, month.atDay(1), month.atEndOfMonth(), month); }

    /** For today: the prices in effect now. */
    BillingState today(UUID tenant, LocalDate today) { return read(tenant, today, today, YearMonth.from(today)); }

    private BillingState read(UUID tenant, LocalDate on, LocalDate yearsAsOf, YearMonth month) {
        List<Held> modules = jdbc.query(MODULES_SQL, (rs, i) -> {
            String key = rs.getString("module_key");
            Timestamp since = rs.getTimestamp("activated_at");
            return new Held(key, rs.getString("name"), rs.getBigDecimal("monthly_price"), "TRIAL".equals(rs.getString("status")),
                    since == null ? null : since.toInstant().atZone(BusinessTime.DEFAULT_ZONE).toLocalDate(), ModuleRules.kind(key) == ModuleRules.Kind.PAID,
                    locked(rs));
        }, java.sql.Date.valueOf(on), tenant, Timestamp.from(on.atStartOfDay(BusinessTime.DEFAULT_ZONE).toInstant()));
        var terms = tiers.termsOn(tenant, on, yearsAsOf);
        String tier = terms.containsKey(InvoiceLines.PLATFORM) ? terms.get(InvoiceLines.PLATFORM).tierCode() : null;
        return new BillingState(tenant, modules, terms, seats(tenant, tier, on), workers(tenant, tier, month.minusMonths(1), on),
                new Discounts(discounts.volumeLadder().stream().map(s -> new Discounts.Step(s.fromModules(), s.pct())).toList(),
                        discounts.partnerDiscounts(tenant, on).stream().map(p -> new Discounts.Partner(p.partnerName(), p.pct(), p.moduleKey())).toList()),
                jdbc.query(STARTED_SQL, (rs, i) -> new Started(rs.getObject("id", UUID.class), rs.getString("module_key"), rs.getString("name"), rs.getString("tier_name"), rs.getString("tier_code"),
                        rs.getBigDecimal("full_amount"), rs.getObject("from_date", LocalDate.class), rs.getObject("period_from", LocalDate.class), rs.getObject("period_to", LocalDate.class), locked(rs)), tenant)
                        // the free core has a catalogue price that nobody is charged; only a tier makes it paid
                        .stream().filter(x -> x.tierCode() != null || ModuleRules.kind(x.moduleKey()) == ModuleRules.Kind.PAID).toList(),
                tiers.owed(tenant).stream().map(o -> new TierDelta(o.subscriptionId(), o.moduleKey(), o.tierName(), o.amount(), o.from(), o.periodStart(), o.periodEnd())).toList(),
                vat.rateFraction(), counted(tenant, month.minusMonths(1)));
    }

    private static final String COUNTED_SQL = """
            SELECT r.id, r.module_key, c.name, r.tier_code, r.quantity, COALESCE(r.units_included, 0) AS included, r.unit_amount, r.paid_from, r.period FROM billing_meter_readings r JOIN module_catalogue c ON c.key = r.module_key
             WHERE r.tenant_id = ? AND r.period <= ? AND r.charge AND r.quantity > COALESCE(r.units_included, 0)
               AND NOT EXISTS (SELECT 1 FROM billing_invoice_lines l JOIN billing_invoices i ON i.id = l.invoice_id WHERE l.source_id = r.id AND l.kind = 'UNITS' AND i.status <> 'VOID')
             ORDER BY r.period, c.sort_order, r.module_key""";

    /** Also of a module that the company has given up since, and of an earlier month that never got an invoice, for example because the company was suspended: that is still owed. */
    private List<Counted> counted(UUID tenant, YearMonth month) {
        return jdbc.query(COUNTED_SQL, (rs, i) -> new Counted(rs.getObject("id", UUID.class), rs.getString("module_key"), rs.getString("name"), rs.getString("tier_code"),
                counting.of(rs.getString("module_key")) == null ? "units" : counting.of(rs.getString("module_key")).units(), rs.getInt("quantity"), rs.getInt("included"), rs.getBigDecimal("unit_amount"), YearMonth.parse(rs.getString("period")),
                rs.getObject("paid_from", LocalDate.class)), tenant, month.toString());
    }

    private static Discounts.Discount locked(java.sql.ResultSet rs) throws java.sql.SQLException {
        BigDecimal pct = rs.getBigDecimal("discount_pct");
        return pct == null ? null : new Discounts.Discount(pct, rs.getString("discount_source"));
    }

    BigDecimal vatFraction() { return vat.rateFraction(); }

    /** Null without a platform tier: a company that has not agreed to a tier is never charged for people. */
    Units seats(UUID tenant, String tier, LocalDate on) {
        if (tier == null) return null;
        TierBillingFacade.UnitPrice p = tiers.unitPrice(tenant, SEAT, tier, on);
        if (p == null) return null;
        Integer included = p.included();
        if (included == null) {
            List<Integer> limit = jdbc.queryForList(INCLUDED_SEATS_SQL, Integer.class, tier, on);
            if (limit.isEmpty()) return null;   // nobody decided how many are included, so nothing can be extra
            included = limit.get(0);
        }
        // Active people only, without those whose seat in a module is paid for. An invitation holds a seat in the usage meter but is not charged until it is accepted.
        SeatCount.Seats n = seatCount.of(tenant, on);
        return new Units(n.billable(), included, p.perUnit(), n.covered() == 0 ? null : n.covered() + (n.covered() == 1 ? " person is" : " people are") + " paid for as a seat in " + String.join(" and ", n.byModule().keySet().stream().map(this::moduleName).toList()));
    }

    private String moduleName(String key) { return jdbc.queryForObject("SELECT COALESCE(short_name, name) FROM module_catalogue WHERE key = ?", String.class, key); }

    /** People without a web sign-in who used an app on at least one day of the month; somebody with a seat is not charged twice. A reading by HandyFlow staff goes first, for apps that do not count yet (Guard). */
    private static final String WORKERS_SQL = """
            SELECT COALESCE((SELECT quantity FROM billing_meter_readings WHERE tenant_id = ? AND meter = 'ACTIVE_WORKERS' AND period = ?),
                   (SELECT NULLIF(count(DISTINCT d.membership_id), 0)::int FROM worker_activity_days d JOIN users u ON u.id = d.membership_id AND u.member_type = 'WORKER' WHERE d.tenant_id = ? AND d.day >= ? AND d.day <= ?))""";

    /** Null when nobody was counted, so nothing is charged. */
    private Units workers(UUID tenant, String tier, YearMonth month, LocalDate on) {
        if (tier == null) return null;
        TierBillingFacade.UnitPrice p = tiers.unitPrice(tenant, WORKER, tier, on);
        if (p == null) return null;
        List<Integer> n = jdbc.queryForList(WORKERS_SQL, Integer.class, tenant, month.toString(), tenant, java.sql.Date.valueOf(month.atDay(1)), java.sql.Date.valueOf(month.atEndOfMonth()));
        return n.isEmpty() || n.get(0) == null ? null : new Units(n.get(0), p.included() == null ? 0 : p.included(), p.perUnit());
    }
}
