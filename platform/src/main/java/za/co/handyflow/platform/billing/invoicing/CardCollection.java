package za.co.handyflow.platform.billing.invoicing;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.payments.Payments;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Charging saved cards for HandyFlow's own invoices. Staff can always press Charge. The daily run on the due date and the retries only work when
 * handyflow.billing.auto-charge is switched on.
 */
@Slf4j
@Service
public class CardCollection {

    static final String LEASE = "billing-card-collection";

    /** Invoices from before the new billing are never charged by themselves. */
    static final String DUE_SQL = """
            SELECT i.id, i.tenant_id, i.invoice_number, i.due_date, i.total - i.amount_paid - i.amount_credited AS balance
              FROM billing_invoices i JOIN tenants t ON t.id = i.tenant_id
             WHERE i.status = 'SENT' AND NOT i.imported AND i.due_date <= ? AND i.total - i.amount_paid - i.amount_credited > 0 AND t.status NOT IN ('SUSPENDED', 'CANCELLED')
             ORDER BY i.due_date, i.invoice_number
            """;

    public record Summary(int charged, int failed, int noAnswerYet) {}

    private final JdbcTemplate jdbc;
    private final Payments payments;
    private final InvoiceEngine engine;
    private final SchedulerLease lease;
    private final PlatformStaffFacade staff;
    private final boolean automatic;
    private final String frontend;

    public CardCollection(JdbcTemplate jdbc, Payments payments, InvoiceEngine engine, SchedulerLease lease, PlatformStaffFacade staff,
                          @Value("${handyflow.billing.auto-charge:false}") boolean automatic, @Value("${app.frontend.url}") String frontend) {
        this.jdbc = jdbc;
        this.payments = payments;
        this.engine = engine;
        this.lease = lease;
        this.staff = staff;
        this.automatic = automatic;
        this.frontend = frontend;
    }

    // ── The company ──────────────────────────────────────────────────────────────

    /** The provider's page for paying one invoice, or, without one, for saving a card. The browser coming back proves nothing; see Payments.check. */
    public Payments.Session session(UUID tenant, UUID invoiceId, boolean consent, UUID user) {
        BigDecimal amount = null;
        if (invoiceId != null) {
            List<Map<String, Object>> i = jdbc.queryForList("SELECT status, total - amount_paid - amount_credited AS balance FROM billing_invoices WHERE id = ? AND tenant_id = ? AND status IN ('SENT', 'PAID', 'CREDITED')", invoiceId, tenant);
            if (i.isEmpty()) throw new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
            amount = (BigDecimal) i.get(0).get("balance");
            if (!"SENT".equals(i.get(0).get("status")) || amount.signum() <= 0) throw new HandyFlowException("This invoice is already settled", HttpStatus.CONFLICT, "ALREADY_PAID");
        }
        String email = jdbc.queryForObject("SELECT COALESCE(NULLIF(billing_email, ''), email) FROM tenants WHERE id = ?", String.class, tenant);
        return payments.startSession(tenant, SubscriptionInvoiceOwner.KIND, invoiceId, amount, email, frontend + "/billing", consent, user);
    }

    // ── HandyFlow staff ──────────────────────────────────────────────────────────

    public Payments.Payment charge(UUID invoiceId, Actor by) {
        List<Map<String, Object>> i = jdbc.queryForList("SELECT tenant_id, invoice_number, status, total - amount_paid - amount_credited AS balance FROM billing_invoices WHERE id = ?", invoiceId);
        if (i.isEmpty()) throw new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        if (!"SENT".equals(i.get(0).get("status"))) throw new HandyFlowException("Only a sent, unpaid invoice can be charged", HttpStatus.CONFLICT, "INVOICE_NOT_SENT");
        BigDecimal balance = (BigDecimal) i.get(0).get("balance");
        Payments.Payment p = payments.charge((UUID) i.get(0).get("tenant_id"), SubscriptionInvoiceOwner.KIND, invoiceId, balance, false, by.id());
        staff.audit(by.id(), by.email(), "CHARGE_CARD", "INVOICE", invoiceId.toString(), (String) i.get(0).get("invoice_number"), Map.of("amount", balance.toPlainString(), "result", p.status()));
        return p;
    }

    // ── Every day ────────────────────────────────────────────────────────────────

    @Scheduled(cron = "0 0 7 * * *", zone = "Africa/Johannesburg")
    public void scheduled() { if (automatic && payments.available()) lease.runExclusively(LEASE, Duration.ofHours(3), this::run); }

    /** Safe to repeat on one day: a charge that failed today moves the next one to a later day, and one without an answer blocks another. */
    public Summary run() {
        LocalDate today = engine.today();
        int ok = 0, failed = 0, waiting = 0;
        List<Map<String, Object>> due = jdbc.queryForList(DUE_SQL, today);
        Set<UUID> withCard = new HashSet<>(payments.withMethod(due.stream().map(d -> (UUID) d.get("tenant_id")).toList()));
        for (Map<String, Object> d : due) {
            UUID id = (UUID) d.get("id"), tenant = (UUID) d.get("tenant_id");
            if (!withCard.contains(tenant)) continue;
            LocalDate next = RetryPlan.next(((java.sql.Date) d.get("due_date")).toLocalDate(), failedDays(payments, id));
            if (next == null || next.isAfter(today)) continue;
            try {
                String status = payments.charge(tenant, SubscriptionInvoiceOwner.KIND, id, (BigDecimal) d.get("balance"), true, PlatformStaffFacade.SYSTEM_ID).status();
                if ("SUCCEEDED".equals(status)) ok++; else if ("FAILED".equals(status)) failed++; else waiting++;
            } catch (HandyFlowException e) {
                if (!"CHARGE_IN_PROGRESS".equals(e.getErrorCode())) log.error("[COLLECTION] {} was not charged", d.get("invoice_number"), e); else waiting++;
            } catch (RuntimeException e) {
                log.error("[COLLECTION] {} was not charged", d.get("invoice_number"), e);
            }
        }
        if (ok + failed + waiting > 0) staff.tell("CARD_COLLECTION", "Cards charged today", ok + " paid, " + failed + " declined, " + waiting + " without an answer yet", null);
        return new Summary(ok, failed, waiting);
    }

    static List<LocalDate> failedDays(Payments payments, UUID invoice) {
        return payments.charges(SubscriptionInvoiceOwner.KIND, invoice).stream().filter(p -> p.automatic() && "FAILED".equals(p.status()))
                .map(p -> p.createdAt().atZone(BusinessTime.DEFAULT_ZONE).toLocalDate()).toList();
    }
}
