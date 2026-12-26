package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.billing.domain.model.PaymentFailureRules;
import za.co.handyflow.platform.billing.invoicing.SubscriptionEvents.Actor;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Unpaid invoices. A company is overdue from the moment the due date of its oldest unpaid invoice has passed; PaymentFailureRules counts 7 and then
 * 30 days from there, never from the day somebody last touched the record (M8). Paying brings a company back from any stage (H6).
 *
 * Until handyflow.billing.overdue-enforce is switched on, the daily job only reports. Invoices from before V1524 (imported) are reported and never
 * start the process.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Overdue {

    static final String LEASE = "billing-overdue";

    private static final String OWING = "i.status = 'SENT' AND i.total - i.amount_paid - i.amount_credited > 0 AND i.due_date < ?";

    static final String COMPANIES_SQL = """
            SELECT i.tenant_id, t.name, s.status, s.past_due_since, MIN(i.due_date) FILTER (WHERE NOT i.imported) AS oldest_due,
                   COALESCE(SUM(i.total - i.amount_paid - i.amount_credited) FILTER (WHERE NOT i.imported), 0) AS owing,
                   COALESCE(SUM(i.total - i.amount_paid - i.amount_credited) FILTER (WHERE i.imported), 0) AS owing_old
              FROM billing_invoices i JOIN tenants t ON t.id = i.tenant_id JOIN subscriptions s ON s.tenant_id = i.tenant_id
             WHERE\s""" + OWING + " GROUP BY i.tenant_id, t.name, s.status, s.past_due_since ORDER BY t.name";

    static final String OLDEST_SQL = "SELECT MIN(i.due_date) FROM billing_invoices i WHERE i.tenant_id = ? AND NOT i.imported AND " + OWING;

    private record Company(UUID id, String name, String status, Instant pastDueSince, LocalDate oldestDue, BigDecimal owing, BigDecimal owingOld) {}

    public record Report(int moved, int alreadyInProcess, List<String> lines) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final SchedulerLease lease;
    private final InvoiceEngine engine;
    private final BillingSettings settings;
    private final SubscriptionEvents events;
    private final PlatformStaffFacade staff;
    private final Clock clock;

    /** Before 02:30, when BillingScheduler suspends companies whose 7 days are over. */
    @Scheduled(cron = "0 15 2 * * *", zone = "Africa/Johannesburg")
    public void scheduled() { lease.runExclusively(LEASE, Duration.ofHours(1), this::run); }

    public Report run() {
        LocalDate today = engine.today();
        int moved = 0, already = 0;
        List<String> lines = new ArrayList<>();
        for (Company c : jdbc.query(COMPANIES_SQL, (rs, i) -> {
            Timestamp since = rs.getTimestamp("past_due_since");
            return new Company(rs.getObject("tenant_id", UUID.class), rs.getString("name"), rs.getString("status"), since == null ? null : since.toInstant(),
                    rs.getObject("oldest_due", LocalDate.class), rs.getBigDecimal("owing"), rs.getBigDecimal("owing_old"));
        }, today)) {
            if (c.oldestDue() == null) { lines.add(c.name() + ": R" + c.owingOld() + " on invoices from before the new billing (never starts the process)"); continue; }
            Instant since = overdueFrom(c.oldestDue());
            String stage = PaymentFailureRules.stage(since, clock.instant()).access().name().toLowerCase().replace('_', '-');
            lines.add(c.name() + ": R" + c.owing() + ", due " + c.oldestDue() + " (" + stage + ")");
            if (!"ACTIVE".equals(c.status())) { already++; continue; }
            if (!settings.overdueOn()) continue;
            try {
                if (Boolean.TRUE.equals(tx.execute(s -> start(c.id(), today)))) moved++;
            } catch (RuntimeException e) {
                lines.add(c.name() + ": could not be moved (" + e.getClass().getSimpleName() + ")");
                log.error("[OVERDUE] failed for tenant {}", c.id(), e);
            }
        }
        if (!lines.isEmpty()) {
            String body = (settings.overdueOn() ? moved + " moved to past due today. " : "Report only: nobody was moved. Switch on with BILLING_OVERDUE_ENFORCE=true. ") + String.join("; ", lines.subList(0, Math.min(30, lines.size())));
            log.warn("[OVERDUE] {}", body);
            try { staff.tell("BILLING_OVERDUE", lines.size() + (lines.size() == 1 ? " company owes" : " companies owe") + " on overdue invoices", body, null); }
            catch (RuntimeException e) { log.error("[OVERDUE] could not post the report", e); }
        }
        return new Report(moved, already, lines);
    }

    /** Reads the oldest unpaid invoice again under the lock, because a payment may have arrived since the list was made. */
    private boolean start(UUID tenant, LocalDate today) {
        engine.lock(tenant);
        LocalDate due = oldestDue(tenant, today);
        if (due == null) return false;
        Instant since = overdueFrom(due);
        int n = jdbc.update("UPDATE subscriptions SET status = 'PAST_DUE', past_due_since = ?, updated_at = ?, version = version + 1 WHERE tenant_id = ? AND status = 'ACTIVE'",
                Timestamp.from(since), now(), tenant);
        if (n == 0) return false;
        changed(tenant);
        events.write(tenant, "PAST_DUE", null, Actor.SYSTEM, PlatformStaffFacade.SYSTEM_ID, "Invoice due " + due + " not paid", Map.of("status", "ACTIVE"),
                Map.of("status", "PAST_DUE", "since", since.toString()), null);
        return true;
    }

    /**
     * After a payment, credit note or void: with nothing overdue left the company is back to ACTIVE, from PAST_DUE and from the suspension that followed
     * it. With something still overdue, the clock moves to the oldest invoice that is. A company that staff suspended stays suspended.
     */
    void settle(UUID tenant, InvoiceEngine.Actor by) {
        LocalDate due = oldestDue(tenant, engine.today());
        if (due != null) {
            if (jdbc.update("UPDATE subscriptions SET past_due_since = ?, updated_at = ?, version = version + 1 WHERE tenant_id = ? AND past_due_since IS NOT NULL AND past_due_since < ? AND status IN ('PAST_DUE', 'SUSPENDED')",
                    Timestamp.from(overdueFrom(due)), now(), tenant, Timestamp.from(overdueFrom(due))) > 0) changed(tenant);
            return;
        }
        int n = jdbc.update("""
            UPDATE subscriptions SET status = 'ACTIVE', past_due_since = NULL, updated_at = ?, version = version + 1
             WHERE tenant_id = ? AND past_due_since IS NOT NULL AND status IN ('PAST_DUE', 'SUSPENDED')
               AND NOT EXISTS (SELECT 1 FROM tenants t WHERE t.id = subscriptions.tenant_id AND t.status IN ('SUSPENDED', 'CANCELLED'))
            """, now(), tenant);
        if (n == 0) return;
        changed(tenant);
        events.write(tenant, "RESTORED", null, by.id().equals(PlatformStaffFacade.SYSTEM_ID) ? Actor.SYSTEM : Actor.STAFF, by.id(), "Nothing overdue any more", null, Map.of("status", "ACTIVE"), null);
    }

    private LocalDate oldestDue(UUID tenant, LocalDate today) { return jdbc.queryForObject(OLDEST_SQL, LocalDate.class, tenant, today); }

    private void changed(UUID tenant) {
        jdbc.update("UPDATE tenants SET token_version = token_version + 1 WHERE id = ?", tenant);
        EntitlementChanges.of(tenant);
    }

    private Timestamp now() { return Timestamp.from(clock.instant()); }

    /** The customer has the whole of the due date to pay. */
    static Instant overdueFrom(LocalDate due) { return due.plusDays(1).atStartOfDay(BusinessTime.DEFAULT_ZONE).toInstant(); }
}
