package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.invoicing.InvoiceVoidedEvent;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.repository.CreditNoteRepository;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceWriteOffRepository;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Voids an invoice that nothing has happened to yet. One approver does it (it needs the credit-note approval permission,
 * since it is a full credit); the audit trail records who and why. An issued invoice's ledger posting is reversed by
 * accounting when it hears {@link InvoiceVoidedEvent}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceVoidService {

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BusinessCalendar calendar;

    private final InvoiceRepository invoiceRepo;
    private final CreditNoteRepository creditNotes;
    private final InvoiceWriteOffRepository writeOffs;
    private final AuditTrailFacade audit;
    private final ApplicationEventPublisher events;

    @Transactional
    public void voidInvoice(TenantId tenantId, UUID invoiceId, String rawReason, UUID by) {
        String reason = VoidRules.cleanReason(rawReason);
        Invoice invoice = invoiceRepo.findActiveByIdWithLineItems(tenantId, invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", invoiceId.toString()));

        boolean pendingCredit = creditNotes.findByInvoice(tenantId, invoiceId).stream()
                .anyMatch(c -> "PENDING_APPROVAL".equals(c.getStatus()));
        boolean pendingWriteOff = writeOffs.findForInvoice(tenantId.getValue(), invoiceId).stream()
                .anyMatch(w -> WriteOffRules.REQUESTED.equals(w.getStatus()));
        String status = invoice.getStatus().name();
        String problem = VoidRules.problem(status, invoice.getAmountPaid(), invoice.getCreditedAmount(),
                invoice.getWrittenOffAmount(), pendingCredit, pendingWriteOff);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "INVOICE_NOT_VOIDABLE");

        invoice.voidInvoice(by, reason);
        invoiceRepo.save(invoice);
        audit.record(tenantId, "INVOICE_VOIDED", "INVOICE", invoiceId, null,
                Map.of("invoiceNumber", invoice.getInvoiceNumber(), "reason", reason, "wasStatus", status));

        if (VoidRules.needsLedgerReversal(status)) {
            LocalDate on = BusinessCalendar.todayOf(calendar, tenantId);
            events.publishEvent(new InvoiceVoidedEvent(tenantId, invoiceId, invoice.getInvoiceNumber(), on, Instant.now()));
        }
        log.info("Invoice {} voided by {} (was {})", invoice.getInvoiceNumber(), by, status);
    }
}
