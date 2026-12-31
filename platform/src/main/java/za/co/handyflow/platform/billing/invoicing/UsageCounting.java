package za.co.handyflow.platform.billing.invoicing;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.admin.TierBillingFacade.Terms;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.UsageMeter;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Counts, just after a month has ended, what every company used of its modules, and keeps it with the price of that moment. The next invoice charges what is above the
 * included number. Companies on a trial or without a tier are counted too, for information, so that prices can be tested before anybody pays them.
 * <p>
 * No number is never taken for zero: {@link #requireCounted} stops the invoice of a company whose module was not counted.
 */
@Slf4j
@Component
public class UsageCounting {

    static final String LEASE = "billing-usage-counting";
    private static final String METER = "UNITS:";

    /** Had the module when the month ended, or until its very end. A module that started after midnight belongs to the new month. */
    private static final String HOLDERS_SQL = """
            SELECT m.tenant_id FROM tenant_modules m
             WHERE m.module_key = ? AND (m.status IN ('ACTIVE', 'TRIAL') OR (m.status = 'CANCELLED' AND m.access_until >= ?)) AND (m.activated_at IS NULL OR m.activated_at < ?)
               AND NOT EXISTS (SELECT 1 FROM billing_meter_readings r WHERE r.tenant_id = m.tenant_id AND r.period = ? AND r.meter = ?)
             ORDER BY m.tenant_id
            """;

    public record Summary(YearMonth month, int counted, List<String> failed) {}

    /** @param quantity null: not counted @param invoice number of the invoice it is on, or null @param stops true when no invoice is made for this company until there is a number */
    public record Reading(UUID tenantId, String tenant, String slug, String moduleKey, String module, String unit, Integer quantity, String source, String tier, Integer included, BigDecimal unitAmount,
                          boolean charge, String invoice, boolean stops) {}

    private final JdbcTemplate jdbc;
    private final TierBillingFacade tiers;
    private final Map<String, UsageMeter> meters = new LinkedHashMap<>();
    private final SchedulerLease lease;
    private final PlatformStaffFacade staff;
    private final Clock clock;

    public UsageCounting(JdbcTemplate jdbc, TierBillingFacade tiers, List<UsageMeter> meters, SchedulerLease lease, PlatformStaffFacade staff, Clock clock) {
        this.jdbc = jdbc; this.tiers = tiers; this.lease = lease; this.staff = staff; this.clock = clock;
        for (UsageMeter m : meters) if (this.meters.put(m.moduleKey(), m) != null) throw new IllegalStateException("Two usage meters for " + m.moduleKey());
    }

    static String meter(String module) { return METER + module; }

    UsageMeter of(String module) { return meters.get(module); }

    /** Every quarter of an hour from five past midnight on the 1st until the invoices are made at six. The first run does the work; the others only pick up what failed. */
    @Scheduled(cron = "0 5/15 0-5 1 * *", zone = "Africa/Johannesburg")
    public void scheduled() { lease.runExclusively(LEASE, Duration.ofMinutes(14), () -> run(YearMonth.from(today()).minusMonths(1))); }

    /** Safe to repeat: a company that has its number is not counted again. */
    public Summary run(YearMonth month) {
        int n = 0;
        List<String> failed = new ArrayList<>();
        for (UsageMeter m : meters.values()) {
            for (UUID tenant : jdbc.queryForList(HOLDERS_SQL, UUID.class, m.moduleKey(), end(month, true), end(month, false), month.toString(), meter(m.moduleKey()))) {
                try {
                    UsageMeter.Count c = m.count(tenant, month);
                    keep(tenant, m.moduleKey(), month, c.quantity(), c.records().toArray(UUID[]::new), null);
                    n++;
                } catch (RuntimeException e) {
                    failed.add(m.moduleKey() + " of " + tenant);
                    log.error("[BILLING] usage of {} in {} could not be counted for tenant={}", m.moduleKey(), month, tenant, e);
                }
            }
        }
        if (n > 0 || !failed.isEmpty()) log.info("[BILLING] usage of {}: {} counted, {} failed", month, n, failed.size());
        return new Summary(month, n, failed);
    }

    private void keep(UUID tenant, String module, YearMonth month, int quantity, UUID[] records, Actor by) {
        LocalDate first = month.atDay(1), last = month.atEndOfMonth();
        Terms t = tiers.termsOn(tenant, last, last).get(module);
        Map<String, Object> m = jdbc.queryForList("SELECT m.status, m.activated_at, s.status AS account FROM tenant_modules m LEFT JOIN subscriptions s ON s.tenant_id = m.tenant_id WHERE m.tenant_id = ? AND m.module_key = ?", tenant, module)
                .stream().findFirst().orElse(Map.of());
        boolean charge = metered(t) && !"TRIAL".equals(m.get("status")) && List.of("ACTIVE", "PAST_DUE").contains(String.valueOf(m.get("account")));
        Timestamp since = (Timestamp) m.get("activated_at");
        LocalDate started = since == null ? first : since.toInstant().atZone(BusinessTime.DEFAULT_ZONE).toLocalDate();
        jdbc.update("""
            INSERT INTO billing_meter_readings (tenant_id, meter, period, quantity, recorded_by, recorded_at, source, module_key, tier_code, tier_name, units_included, unit_amount, charge, paid_from, counted)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::uuid[])
            ON CONFLICT (tenant_id, meter, period) DO UPDATE SET quantity = EXCLUDED.quantity, recorded_by = EXCLUDED.recorded_by, recorded_at = EXCLUDED.recorded_at, source = EXCLUDED.source,
                tier_code = EXCLUDED.tier_code, tier_name = EXCLUDED.tier_name, units_included = EXCLUDED.units_included, unit_amount = EXCLUDED.unit_amount, charge = EXCLUDED.charge, paid_from = EXCLUDED.paid_from,
                counted = COALESCE(EXCLUDED.counted, billing_meter_readings.counted)
            """, tenant, meter(module), month.toString(), quantity, by == null ? null : by.id(), Timestamp.from(clock.instant()), by == null ? "COUNTED" : "ENTERED", module, t == null ? null : t.tierCode(), t == null ? null : t.tierName(),
                t == null ? null : t.unitsIncluded(), t == null ? null : t.unitAmount(), charge, Date.valueOf(started.isAfter(first) && !started.isAfter(last) ? started : first), records == null ? null : literal(records));
    }

    /** One more unit has a price, and no fixed number was agreed that is charged with the tier. */
    static boolean metered(Terms t) { return t != null && t.unitAmount() != null && t.quantity() == null && !t.moduleKey().startsWith(InvoiceLines.PLATFORM); }

    // ── For the invoice ──────────────────────────────────────────────────────────

    /** Refuses with USAGE_MISSING when a number is missing that decides what this company pays: units above the included number, or people who are left out of the platform seats. */
    void requireCounted(UUID tenant, YearMonth month) {
        List<String> missing = missing(tenant, month);
        if (!missing.isEmpty()) throw new HandyFlowException("The usage of " + String.join(", ", missing) + " in " + month.format(InvoiceLines.MONTH) + " was not counted. Enter the number, then make the invoice.", HttpStatus.CONFLICT, "USAGE_MISSING");
    }

    private List<String> missing(UUID tenant, YearMonth month) {
        List<String> out = new ArrayList<>();
        List<String> have = jdbc.queryForList("SELECT module_key FROM billing_meter_readings WHERE tenant_id = ? AND period = ? AND module_key IS NOT NULL", String.class, tenant, month.toString());
        List<String> trials = jdbc.queryForList("SELECT module_key FROM tenant_modules WHERE tenant_id = ? AND status = 'TRIAL'", String.class, tenant);
        for (Terms t : tiers.termsOn(tenant, month.atEndOfMonth(), month.atEndOfMonth()).values()) {
            UsageMeter m = meters.get(t.moduleKey());
            boolean decides = metered(t) || (m != null && m.seats() && t.quantity() == null && t.amount().signum() > 0);
            if (decides && !have.contains(t.moduleKey()) && !trials.contains(t.moduleKey())) out.add(t.moduleKey());
        }
        return out;
    }

    // ── For HandyFlow staff ──────────────────────────────────────────────────────

    /** Every number of a month, the missing ones first. */
    public List<Reading> list(YearMonth month) {
        List<Reading> out = new ArrayList<>();
        for (Map<String, Object> c : jdbc.queryForList("SELECT DISTINCT t.id, t.name, t.slug FROM tenants t JOIN tenant_module_subscriptions s ON s.tenant_id = t.id WHERE s.effective_from <= ? AND (s.effective_to IS NULL OR s.effective_to > ?) ORDER BY t.name",
                Date.valueOf(month.atEndOfMonth()), Date.valueOf(month.atEndOfMonth()))) {
            if (!month.isBefore(YearMonth.from(today()))) break;   // the month is not over
            for (String key : missing((UUID) c.get("id"), month))
                out.add(new Reading((UUID) c.get("id"), (String) c.get("name"), (String) c.get("slug"), key, name(key), units(key), null, null, null, null, null, false, null, true));
        }
        out.addAll(jdbc.query("""
            SELECT r.*, t.name, t.slug, COALESCE(c.short_name, c.name) AS module_name,
                   (SELECT i.invoice_number FROM billing_invoice_lines l JOIN billing_invoices i ON i.id = l.invoice_id WHERE l.source_id = r.id AND l.kind = 'UNITS' AND i.status <> 'VOID' LIMIT 1) AS invoice_number
              FROM billing_meter_readings r JOIN tenants t ON t.id = r.tenant_id LEFT JOIN module_catalogue c ON c.key = r.module_key
             WHERE r.period = ? AND r.module_key IS NOT NULL ORDER BY t.name, module_name
            """, (rs, i) -> new Reading(rs.getObject("tenant_id", UUID.class), rs.getString("name"), rs.getString("slug"), rs.getString("module_key"), rs.getString("module_name"), units(rs.getString("module_key")), rs.getInt("quantity"),
                rs.getString("source"), rs.getString("tier_name"), rs.getObject("units_included", Integer.class), rs.getBigDecimal("unit_amount"), rs.getBoolean("charge"), rs.getString("invoice_number"), false), month.toString()));
        return out;
    }

    /** A number that could not be counted, or that was wrong. Refused once it is on an invoice: void that first. */
    public void enter(String slug, String module, YearMonth month, int quantity, Actor by) {
        if (quantity < 0) throw bad("The number cannot be negative.", "QUANTITY_NEGATIVE");
        if (!month.isBefore(YearMonth.from(today()))) throw bad("That month is not over yet.", "MONTH_NOT_OVER");
        List<UUID> tenant = jdbc.queryForList("SELECT t.id FROM tenants t JOIN tenant_modules m ON m.tenant_id = t.id AND m.module_key = ? WHERE t.slug = ?", UUID.class, module, slug);
        if (tenant.isEmpty()) throw new HandyFlowException("This company never had that module.", HttpStatus.NOT_FOUND, "NOT_FOUND");
        List<Integer> was = jdbc.queryForList("SELECT quantity FROM billing_meter_readings WHERE tenant_id = ? AND meter = ? AND period = ?", Integer.class, tenant.get(0), meter(module), month.toString());
        try { keep(tenant.get(0), module, month, quantity, null, by); }
        catch (DataIntegrityViolationException e) { throw new HandyFlowException("This number is on an invoice. Void the invoice first.", HttpStatus.CONFLICT, "READING_INVOICED"); }
        staff.audit(by.id(), by.email(), "RECORD_USAGE", "TENANT", slug, slug, Map.of("module", module, "month", month.toString(), "count", quantity, "before", was.isEmpty() ? "none" : was.get(0).toString()));
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private String units(String module) { UsageMeter m = meters.get(module); return m == null ? "units" : m.units(); }

    private String name(String module) { return jdbc.queryForList("SELECT COALESCE(short_name, name) FROM module_catalogue WHERE key = ?", String.class, module).stream().findFirst().orElse(module); }

    /** The first moment of the last day, or the moment after the month. */
    private static Timestamp end(YearMonth m, boolean lastDay) { Instant i = (lastDay ? m.atEndOfMonth() : m.plusMonths(1).atDay(1)).atStartOfDay(BusinessTime.DEFAULT_ZONE).toInstant(); return Timestamp.from(i); }

    private static String literal(UUID[] ids) { StringBuilder b = new StringBuilder("{"); for (UUID u : ids) b.append(b.length() == 1 ? "" : ",").append(u); return b.append('}').toString(); }

    private LocalDate today() { return LocalDate.ofInstant(clock.instant(), BusinessTime.DEFAULT_ZONE); }

    private static HandyFlowException bad(String message, String code) { return new HandyFlowException(message, HttpStatus.UNPROCESSABLE_ENTITY, code); }
}
