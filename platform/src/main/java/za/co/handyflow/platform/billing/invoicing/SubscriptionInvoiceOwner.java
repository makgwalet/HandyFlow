package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.notifications.application.BillingRecipients;
import za.co.handyflow.platform.payments.PaymentOwner;
import za.co.handyflow.platform.payments.Payments;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a card payment means for a HandyFlow invoice. The invoice rules stay in {@link SubscriptionInvoices}; a payment also ends the overdue process there. */
@Slf4j
@Component
@RequiredArgsConstructor
class SubscriptionInvoiceOwner implements PaymentOwner {

    static final String KIND = "SUBSCRIPTION_INVOICE";

    private final JdbcTemplate jdbc;
    private final SubscriptionInvoices invoices;
    private final InvoiceEngine engine;
    private final EmailService email;
    private final BillingRecipients recipients;
    private final PlatformStaffFacade staff;
    private final ObjectProvider<Payments> payments;   // Payments knows its owners, so this is only looked up when a message is written
    private final Clock clock;

    @Override public String kind() { return KIND; }

    @Override
    public String paid(Paid p) {
        engine.lock(p.tenantId());
        List<Map<String, Object>> i = jdbc.queryForList("SELECT status, total - amount_paid - amount_credited AS balance FROM billing_invoices WHERE id = ? AND tenant_id = ? FOR UPDATE", p.ownerId(), p.tenantId());
        if (i.isEmpty()) return "there is no such invoice for this company";
        String status = (String) i.get(0).get("status");
        if (!"SENT".equals(status)) return "the invoice is " + status.toLowerCase(java.util.Locale.ROOT) + " already";
        BigDecimal balance = (BigDecimal) i.get(0).get("balance");
        if (p.amount().compareTo(balance) > 0) return "only R" + balance + " is still owed";
        invoices.pay(p.ownerId(), p.amount(), "CARD", p.reference(), p.on(), p.paymentId().toString(), Actor.SYSTEM);
        return null;
    }

    /**
     * Money handed back on a paid invoice needs a credit note for the VAT. It carries the two people of the refund. What was paid goes down and what was
     * credited goes up by the same amount, so nothing is owed again.
     */
    @Override
    public void refunded(Refunded r) {
        engine.lock(r.tenantId());
        Map<String, Object> i = jdbc.queryForMap("SELECT invoice_number, total, vat_rate, amount_credited FROM billing_invoices WHERE id = ? AND tenant_id = ? FOR UPDATE", r.ownerId(), r.tenantId());
        BigDecimal ex = r.amount().divide(BigDecimal.ONE.add((BigDecimal) i.get("vat_rate")), 2, RoundingMode.HALF_UP);
        Timestamp now = Timestamp.from(clock.instant());
        String number = String.format("HF-CN-%d-%04d", engine.today().getYear(), jdbc.queryForObject("SELECT nextval('billing_credit_note_seq')", Long.class));
        jdbc.update("""
            INSERT INTO billing_credit_notes (id, credit_number, invoice_id, tenant_id, subtotal, vat_amount, total, reason, status, requested_by, requested_at, decided_by, decided_at, self_approved)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'APPROVED', ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), number, r.ownerId(), r.tenantId(), ex, r.amount().subtract(ex), r.amount(), "Refunded to the card: " + (r.reason().length() > 470 ? r.reason().substring(0, 470) : r.reason()),
                r.requestedBy(), now, r.approvedBy(), now, r.selfApproved());
        boolean all = ((BigDecimal) i.get("amount_credited")).add(r.amount()).compareTo((BigDecimal) i.get("total")) >= 0;
        jdbc.update("UPDATE billing_invoices SET amount_paid = amount_paid - ?, amount_credited = amount_credited + ?, status = CASE WHEN ? THEN 'CREDITED' ELSE status END, updated_at = ? WHERE id = ?", r.amount(), r.amount(), all, now, r.ownerId());
        staff.audit(r.approvedBy(), "refund", "REFUND_CREDIT_NOTE", "INVOICE", r.ownerId().toString(), (String) i.get("invoice_number"), Map.of("creditNote", number, "total", r.amount().toPlainString()));
    }

    /** A company hears of every payment, of every automatic charge that failed, and when its bank wants it to confirm. Staff see their own attempts on the screen. */
    @Override
    public void told(UUID tenant, UUID invoice, boolean automatic, boolean success, String failure, String actionUrl) {
        if (!success && !automatic && actionUrl == null) return;
        Map<String, Object> i = jdbc.queryForMap("SELECT i.invoice_number, i.total, i.due_date, t.name FROM billing_invoices i JOIN tenants t ON t.id = i.tenant_id WHERE i.id = ? AND i.tenant_id = ?", invoice, tenant);
        String number = (String) i.get("invoice_number"), name = (String) i.get("name"), subject, html;
        if (success) {
            subject = "Payment received for HandyFlow invoice " + number;
            html = EmailTemplates.cardPaymentReceived(name, number);
        } else if (failure == null) {
            subject = "Please confirm your payment for HandyFlow invoice " + number;
            html = EmailTemplates.cardPaymentConfirm(name, number);
        } else {
            LocalDate next = RetryPlan.next(((java.sql.Date) i.get("due_date")).toLocalDate(), CardCollection.failedDays(payments.getObject(), invoice));
            subject = (next == null ? "Last try: we" : "We") + " could not charge your card for HandyFlow invoice " + number;
            html = EmailTemplates.cardPaymentFailed(name, number, failure, next);
            if (next == null) staff.tell("CARD_COLLECTION_ENDED", "Card declined four times: " + number, name + " has been asked to pay another way. Last reason: " + failure, tenant);
        }
        for (var r : recipients.resolveBillingRecipients(TenantId.of(tenant))) {
            try { email.send(r.email(), subject, html); } catch (RuntimeException e) { log.error("[COLLECTION] no message for invoice {}", number, e); }
        }
    }
}
