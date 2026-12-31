package za.co.handyflow.platform.usage.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementSource;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * What a business has used. Report mode: nothing here blocks anything. Seats are the active people plus invitations
 * still waiting (they hold a seat until accepted, cancelled or expired), without those whose seat in a module is paid for ({@code SeatCount}). Suspended people do not count. Everyone in
 * the users table is internal staff; client and portal people live elsewhere and are not counted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UsageService {

    static final ZoneId SA = ZoneId.of("Africa/Johannesburg");
    public static final String INVOICES = "INVOICES_ISSUED", QUOTES = "QUOTES_ISSUED", SEATS = "SEATS";

    private final JdbcTemplate jdbc;
    /** The tier and its limits. */
    private final EntitlementSource entitlements;
    /** Optional so a service built by hand in a test still works. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.SeatCount seatCount;

    public record Meter(long used, Integer limit, Integer percent, String level) {}

    /** @param tier null when none has been assigned; then there are no limits to show */
    public record Snapshot(String period, String tier, boolean limitsProvisional, Meter invoices, Meter seats,
                           long activeUsers, long pendingInvitations, Meter quotes) {}

    @Transactional(readOnly = true)
    public Snapshot snapshot(TenantId tenantId) { return snapshot(tenantId, LocalDate.now(SA)); }

    @Transactional(readOnly = true)
    public Snapshot snapshot(TenantId tenantId, LocalDate today) {
        String period = String.format("%04d-%02d", today.getYear(), today.getMonthValue());
        EntitlementSnapshot plan = entitlements.of(tenantId);
        String tier = plan.usageTier();
        Integer invoiceLimit = limit(plan, INVOICES), seatLimit = limit(plan, SEATS), quoteLimit = limit(plan, QUOTES);
        boolean provisional = plan.limits().values().stream().anyMatch(EntitlementSnapshot.Limit::provisional);

        Long issued = single("SELECT count(*) FROM usage_events WHERE tenant_id = ? AND metric = ? AND period = ?",
                Long.class, tenantId.getValue(), INVOICES, period);
        Long quoted = single("SELECT count(*) FROM usage_events WHERE tenant_id = ? AND metric = ? AND period = ?",
                Long.class, tenantId.getValue(), QUOTES, period);
        long qts = quoted == null ? 0 : quoted;
        Long active = people(tenantId.getValue());
        Long invited = single("SELECT count(*) FROM user_invitations WHERE tenant_id = ? AND status = 'PENDING' AND expires_at > now()",
                Long.class, tenantId.getValue());
        long inv = issued == null ? 0 : issued, act = active == null ? 0 : active, pend = invited == null ? 0 : invited;

        Snapshot s = new Snapshot(period, tier, provisional,
                new Meter(inv, invoiceLimit, UsageRules.percent(inv, invoiceLimit), UsageRules.level(inv, invoiceLimit)),
                new Meter(act + pend, seatLimit, UsageRules.percent(act + pend, seatLimit), UsageRules.level(act + pend, seatLimit)),
                act, pend, new Meter(qts, quoteLimit, UsageRules.percent(qts, quoteLimit), UsageRules.level(qts, quoteLimit)));
        report(tenantId, s);
        return s;
    }

    /**
     * One line of the Usage screen.
     *
     * @param used     null when it is not measured, or nothing was recorded for the period. Never zero for "not known"
     * @param forecast for the running month: where it will end if it goes on like this
     */
    public record MeterLine(String key, String label, String unit, Long used, Integer limit, Integer percent, String level, Long forecast, boolean monthly) {}

    /** @param period the month looked at @param current true for the running month @param tier null when none has been assigned; then there are no limits to show */
    public record Meters(String period, boolean current, String tier, List<MeterLine> lines) {}

    @Transactional(readOnly = true)
    public Meters meters(TenantId tenantId, java.time.YearMonth month, LocalDate today) {
        EntitlementSnapshot plan = entitlements.of(tenantId);
        java.util.UUID t = tenantId.getValue();
        String period = month.toString();
        boolean current = month.equals(java.time.YearMonth.from(today));
        java.util.function.Function<String, Long> events = metric -> single("SELECT count(*) FROM usage_events WHERE tenant_id = ? AND metric = ? AND period = ?", Long.class, t, metric, period);
        // People are counted now; nobody recorded how many there were in an earlier month.
        Long seats = !current ? null : people(t);
        Long invited = seats == null ? null : single("SELECT count(*) FROM user_invitations WHERE tenant_id = ? AND status = 'PENDING' AND expires_at > now()", Long.class, t);
        if (seats != null && invited != null) seats += invited;
        Long workers = single("SELECT COALESCE((SELECT quantity FROM billing_meter_readings WHERE tenant_id = ? AND meter = 'ACTIVE_WORKERS' AND period = ?), (SELECT NULLIF(count(DISTINCT d.membership_id), 0) FROM worker_activity_days d JOIN users u ON u.id = d.membership_id AND u.member_type = 'WORKER' WHERE d.tenant_id = ? AND d.day >= ? AND d.day <= ?))",
                Long.class, t, period, t, java.sql.Date.valueOf(month.atDay(1)), java.sql.Date.valueOf(month.atEndOfMonth()));
        return new Meters(period, current, plan.usageTier(), List.of(
                line("SEATS", "People", "people", seats, limit(plan, SEATS), null, false),
                line("ACTIVE_WORKERS", "Active field workers", "workers", workers, null, null, true),
                line(INVOICES, "Invoices sent", "invoices", events.apply(INVOICES), limit(plan, INVOICES), today(current, today), true),
                line(QUOTES, "Quotes sent", "quotes", events.apply(QUOTES), limit(plan, QUOTES), today(current, today), true),
                // Files and messages are kept by many modules and nobody adds them up yet. Saying nothing is better than saying zero.
                line("STORAGE_MB", "File storage", "MB", null, null, null, false),
                line("MESSAGES", "Emails and SMS", "messages", null, null, null, true)));
    }

    /** Active people, without those whose seat in a module is paid for: the same number as on the invoice. */
    private Long people(java.util.UUID tenant) {
        if (seatCount == null) return single("SELECT count(*) FROM users WHERE tenant_id = ? AND status = 'ACTIVE' AND member_type <> 'WORKER'", Long.class, tenant);
        try { return (long) seatCount.now(tenant).billable(); }
        catch (RuntimeException e) { log.warn("[USAGE] seats not counted for tenant={}: {}", tenant, e.getMessage()); return null; }
    }

    private static LocalDate today(boolean current, LocalDate today) { return current ? today : null; }

    private static MeterLine line(String key, String label, String unit, Long used, Integer limit, LocalDate today, boolean monthly) {
        return new MeterLine(key, label, unit, used, limit, used == null ? null : UsageRules.percent(used, limit), used == null ? UsageRules.NO_LIMIT : UsageRules.level(used, limit),
                used == null || today == null ? null : UsageRules.forecast(used, today.getDayOfMonth(), today.lengthOfMonth()), monthly);
    }

    /** One log line per look when a meter is at 80% or more, so the pattern can be reviewed before anything is enforced. */
    private void report(TenantId tenantId, Snapshot s) {
        for (var e : List.of(java.util.Map.entry(INVOICES, s.invoices()), java.util.Map.entry(QUOTES, s.quotes()), java.util.Map.entry(SEATS, s.seats()))) {
            String level = e.getValue().level();
            if (UsageRules.NONE.equals(level) || UsageRules.NO_LIMIT.equals(level)) continue;
            log.warn("USAGE-REPORT tenant={} metric={} used={} limit={} level={} tier={} provisional={} (report mode, nothing blocked)",
                    tenantId.getValue(), e.getKey(), e.getValue().used(), e.getValue().limit(), level, s.tier(), s.limitsProvisional());
        }
    }

    private static Integer limit(EntitlementSnapshot plan, String metric) {
        EntitlementSnapshot.Limit l = plan.limits().get(metric);
        return l == null ? null : l.value();
    }

    private <T> T single(String sql, Class<T> type, Object... args) {
        List<T> rows = jdbc.queryForList(sql, type, args);
        return rows.isEmpty() ? null : rows.get(0);
    }
}
