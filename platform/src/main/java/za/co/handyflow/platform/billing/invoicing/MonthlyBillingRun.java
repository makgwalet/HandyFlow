package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Makes every paying company's invoice for the month. Runs at 06:00 on the first five days: the first day does the work, the others only pick up
 * what failed or was missed while the server was down. One company that fails does not stop the rest.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MonthlyBillingRun {

    static final String LEASE = "billing-monthly-run";

    /** Companies in good standing or within their 7 days. A trial, a suspended or a cancelled company is not charged for a new month. */
    static final String WHO_SQL = """
            SELECT s.tenant_id FROM subscriptions s JOIN tenants t ON t.id = s.tenant_id
             WHERE s.status IN ('ACTIVE', 'PAST_DUE') AND t.status NOT IN ('SUSPENDED', 'CANCELLED')
               AND NOT EXISTS (SELECT 1 FROM billing_invoices i WHERE i.tenant_id = s.tenant_id AND i.kind = 'MONTHLY' AND i.period_start = ? AND i.status <> 'VOID')
             ORDER BY t.name, s.tenant_id
            """;

    public record Summary(YearMonth month, int made, int sent, int nothingToCharge, List<String> failed, BigDecimal total) {}

    private final JdbcTemplate jdbc;
    private final SchedulerLease lease;
    private final InvoiceEngine engine;
    private final SubscriptionInvoices invoices;
    private final BillingSettings settings;
    private final PlatformStaffFacade staff;

    @Scheduled(cron = "0 0 6 1-5 * *", zone = "Africa/Johannesburg")
    public void scheduled() {
        lease.runExclusively(LEASE, Duration.ofHours(2), () -> run(YearMonth.from(engine.today())));
    }

    /** Safe to repeat: a company that has its invoice is not picked up again. */
    public Summary run(YearMonth month) {
        int made = 0, sent = 0, nothing = 0;
        BigDecimal total = BigDecimal.ZERO;
        List<String> failed = new ArrayList<>();
        for (UUID tenant : jdbc.queryForList(WHO_SQL, UUID.class, month.atDay(1))) {
            try {
                InvoiceEngine.Made m = engine.monthly(tenant, month, InvoiceEngine.Actor.SYSTEM);
                if (m.id() == null) { nothing++; continue; }
                made++;
                total = total.add(m.total());
                if (settings.autoSend()) { invoices.send(m.id(), InvoiceEngine.Actor.SYSTEM); sent++; }
            } catch (HandyFlowException e) {
                if ("INVOICE_EXISTS".equals(e.getErrorCode())) continue;   // another server, or a person, was first
                failed.add(name(tenant) + ": " + e.getMessage());
                log.error("[BILLING] {} failed for tenant {}", month, tenant, e);
            } catch (RuntimeException e) {
                failed.add(name(tenant) + ": " + e.getClass().getSimpleName());
                log.error("[BILLING] {} failed for tenant {}", month, tenant, e);
            }
        }
        Summary s = new Summary(month, made, sent, nothing, failed, total);
        if (made > 0 || !failed.isEmpty() || engine.today().getDayOfMonth() == 1) tell(s);
        log.info("[BILLING] {}: {} made, {} sent, {} with nothing to charge, {} failed", month, made, sent, nothing, failed.size());
        return s;
    }

    private void tell(Summary s) {
        StringBuilder b = new StringBuilder(s.made() + (s.made() == 1 ? " invoice" : " invoices") + ", R" + s.total().toPlainString() + " including VAT. "
                + (settings.autoSend() ? s.sent() + " sent." : "They are drafts: check and send them under Invoices.")
                + " " + s.nothingToCharge() + (s.nothingToCharge() == 1 ? " company" : " companies") + " had nothing to charge.");
        if (!s.failed().isEmpty()) b.append(" ").append(s.failed().size()).append(" failed and will be tried again tomorrow until the 5th: ")
                .append(String.join("; ", s.failed().subList(0, Math.min(20, s.failed().size()))));
        try {
            staff.tell(s.failed().isEmpty() ? "BILLING_RUN" : "BILLING_RUN_FAILED", "Invoices for " + s.month().format(InvoiceLines.MONTH), b.toString(), null);
        } catch (RuntimeException e) {
            log.error("[BILLING] could not post the run summary", e);   // the invoices stand
        }
    }

    private String name(UUID tenant) {
        List<String> n = jdbc.queryForList("SELECT name FROM tenants WHERE id = ?", String.class, tenant);
        return n.isEmpty() ? tenant.toString() : n.get(0);
    }
}
