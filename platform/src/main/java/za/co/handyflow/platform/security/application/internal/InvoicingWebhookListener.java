package za.co.handyflow.platform.security.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.invoicing.CreditNoteIssuedEvent;
import za.co.handyflow.platform.invoicing.InvoiceIssuedEvent;
import za.co.handyflow.platform.invoicing.InvoicePaymentRecordedEvent;
import za.co.handyflow.platform.invoicing.InvoiceVoidedEvent;
import za.co.handyflow.platform.invoicing.ReceiptRecordedEvent;

/**
 * Sends invoicing events to the company's webhook subscriptions (the same signed, retrying delivery the security events use).
 * A failure here is logged and swallowed: a webhook must never stop an invoice being issued or a payment being recorded.
 */
@Slf4j
@Component
public class InvoicingWebhookListener {

    @Autowired(required = false)
    private PublicApiService webhooks;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(InvoiceIssuedEvent e) {
        send(e.tenantId(), InvoicingWebhookRules.INVOICE_ISSUED, e.invoiceId(), e.occurredOn(),
                InvoicingWebhookRules.invoiceIssued(e.invoiceId(), e.invoiceNumber(), e.customerId(), e.subtotal(), e.vatTotal(), e.total()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(InvoicePaymentRecordedEvent e) {
        send(e.tenantId(), InvoicingWebhookRules.INVOICE_PAYMENT, e.paymentEventId() != null ? e.paymentEventId() : e.invoiceId(), e.occurredOn(),
                InvoicingWebhookRules.invoicePayment(e.invoiceId(), e.invoiceNumber(), e.amountPaid()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(InvoiceVoidedEvent e) {
        send(e.tenantId(), InvoicingWebhookRules.INVOICE_VOIDED, e.invoiceId(), e.occurredOn(),
                InvoicingWebhookRules.invoiceVoided(e.invoiceId(), e.invoiceNumber(), e.voidedOn()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(CreditNoteIssuedEvent e) {
        send(e.tenantId(), InvoicingWebhookRules.CREDIT_NOTE_ISSUED, e.creditNoteId(), e.occurredOn(),
                InvoicingWebhookRules.creditNote(e.creditNoteId(), e.creditNoteNumber(), e.invoiceId(), e.invoiceNumber(), e.subtotal(), e.vatTotal(), e.total()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(ReceiptRecordedEvent e) {
        send(e.tenantId(), InvoicingWebhookRules.RECEIPT_RECORDED, e.receiptId(), e.occurredOn(),
                InvoicingWebhookRules.receipt(e.receiptId(), e.receiptNumber(), e.customerId(), e.amount(), e.receivedOn(), e.reference(), e.invoiceNumbers()));
    }

    private void send(za.co.handyflow.platform.shared.TenantId tenant, String type, java.util.UUID id, java.time.Instant at, java.util.Map<String, Object> data) {
        if (webhooks == null || tenant == null) return;
        try {
            webhooks.dispatchWebhookEvent(tenant, type, id, InvoicingWebhookRules.json(type, at, data));
        } catch (Exception ex) {
            log.warn("[Webhook] Could not queue {} for tenant {}: {}", type, tenant, ex.getMessage());
        }
    }
}
