package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceLineItem;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceType;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.invoicing.dto.AddLineItemRequest;
import za.co.handyflow.platform.invoicing.dto.InvoiceDocumentRequest;
import za.co.handyflow.platform.invoicing.dto.InvoiceResponse;
import za.co.handyflow.platform.invoicing.dto.InvoiceSentResponse;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Writing an invoice directly (without a quote): create a draft with its lines in one transaction, rewrite a draft, and email
 * an issued invoice to its client. Issuing, payments and credit notes stay in {@link InvoiceService}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceComposeService {

    private final InvoiceRepository invoiceRepo;
    private final InvoiceQueryService queryService;
    private final InvoiceNumberGenerator invoiceNumberGenerator;
    private final CrmFacade crmFacade;
    private final TenantFacade tenantFacade;
    private final EmailService emailService;
    private final InvoicePdfService invoicePdfService;
    private final DocumentVatPolicy vatPolicy;

    @Transactional
    public InvoiceResponse create(TenantId tenantId, InvoiceDocumentRequest req) {
        check(tenantId, req);
        Invoice invoice = Invoice.createDraft(tenantId, req.customerId(), invoiceNumberGenerator.next(tenantId),
                req.title().trim(), null, null);
        fill(invoice, tenantId, req);
        invoiceRepo.save(invoice);
        if (req.customerId() != null) {
            try {
                crmFacade.notifyInvoiceLinked(tenantId, req.customerId(), invoice.getId(), null);
            } catch (RuntimeException e) {
                log.warn("Could not record invoice={} on the customer timeline: {}", invoice.getInvoiceNumber(), e.getMessage());
            }
        }
        log.info("Created draft invoice={} tenant={} lines={}", invoice.getInvoiceNumber(), tenantId, invoice.getLineItems().size());
        return queryService.getInvoice(tenantId, invoice.getId());
    }

    /** Replaces a draft's header and lines. An issued invoice is a tax document and is refused (409). */
    @Transactional
    public InvoiceResponse update(TenantId tenantId, UUID id, InvoiceDocumentRequest req) {
        Invoice invoice = invoiceRepo.findActiveByIdWithLineItems(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", id.toString()));
        String notDraft = DocumentRules.editProblem(invoice.getStatus().name(), "invoice");
        if (notDraft != null) throw new IllegalStateException(notDraft);
        if (invoice.getInvoiceType() != InvoiceType.STANDARD) {
            throw new IllegalStateException("Only a standard draft invoice can be edited here");
        }
        check(tenantId, req);
        fill(invoice, tenantId, req);
        invoiceRepo.save(invoice);
        log.info("Edited draft invoice={} lines={}", invoice.getInvoiceNumber(), invoice.getLineItems().size());
        return queryService.getInvoice(tenantId, id);
    }

    /**
     * Emails the invoice PDF to the client now and tells the caller if that did not work (the older fire-and-forget senders
     * log and carry on, which is no use to someone who pressed "Email invoice"). Sending again is allowed; each send is
     * written to the customer's communication log.
     */
    public InvoiceSentResponse send(TenantId tenantId, UUID id, UUID userId) {
        Invoice invoice = invoiceRepo.findActiveByIdWithLineItems(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", id.toString()));
        String email = clientEmail(invoice, tenantId);
        String problem = DocumentRules.sendProblem(invoice.getStatus().name(), email);
        if (problem != null) throw new IllegalArgumentException(problem);
        String clientName = clientName(invoice, tenantId);
        String company = tenantFacade.findTenantDetails(tenantId).map(t -> t.companyName()).orElse("Your supplier");
        byte[] pdf = invoicePdfService.generateInvoicePdf(invoice.getId(), tenantId);
        try {
            emailService.sendNow(email.trim(),
                    "Invoice " + invoice.getInvoiceNumber() + " from " + company,
                    EmailTemplates.invoiceGeneratedWithPdf(company, invoice.getInvoiceNumber(), clientName,
                            DocumentRules.money(invoice.getTotal())),
                    invoice.getInvoiceNumber() + ".pdf", pdf);
        } catch (Exception e) {
            log.error("Could not email invoice={} to={}: {}", invoice.getInvoiceNumber(), email, e.getMessage());
            throw new HandyFlowException("The email could not be sent. Check the address and try again, or download the PDF.",
                    HttpStatus.BAD_GATEWAY, "EMAIL_FAILED");
        }
        if (invoice.getCustomerId() != null) {
            try {
                crmFacade.logCommunication(tenantId, invoice.getCustomerId(), "EMAIL", "OUTBOUND",
                        "Invoice " + invoice.getInvoiceNumber() + " emailed to " + clientName, Instant.now(), userId);
            } catch (RuntimeException e) {
                log.warn("Invoice={} was emailed but could not be logged: {}", invoice.getInvoiceNumber(), e.getMessage());
            }
        }
        return new InvoiceSentResponse(invoice.getInvoiceNumber(), email.trim());
    }

    private void check(TenantId tenantId, InvoiceDocumentRequest req) {
        String problem = DocumentRules.titleProblem(req.title());
        if (problem == null) problem = DocumentRules.clientProblem(req.customerId(), req.walkinClientName());
        if (problem == null) problem = DocumentRules.linesProblem(DocumentVatPolicy.asLines(req.lines()), true);
        if (problem != null) throw new IllegalArgumentException(problem);
        if (req.customerId() != null && !crmFacade.customerExists(tenantId, req.customerId())) {
            throw new ResourceNotFoundException("Customer", req.customerId().toString());
        }
    }

    private void fill(Invoice invoice, TenantId tenantId, InvoiceDocumentRequest req) {
        invoice.editDraft(req.customerId(), req.title().trim(), blankToNull(req.notes()),
                blankToNull(req.walkinClientName()), blankToNull(req.walkinClientEmail()), blankToNull(req.walkinClientPhone()));
        List<AddLineItemRequest> lines = req.lines();
        for (int i = 0; i < lines.size(); i++) {
            AddLineItemRequest l = lines.get(i);
            invoice.addLineItem(InvoiceLineItem.create(invoice, tenantId, l.catalogueItemId(), l.description().trim(), l.unit().trim(),
                    l.quantity(), l.unitPrice(), vatPolicy.rateFor(tenantId, l), i));
        }
        invoice.recalculateTotals();
    }

    private String clientEmail(Invoice invoice, TenantId tenantId) {
        if (invoice.getCustomerId() != null) {
            return crmFacade.findCustomerById(tenantId, invoice.getCustomerId()).map(c -> c.email()).orElse(null);
        }
        return invoice.getWalkinClientEmail();
    }

    private String clientName(Invoice invoice, TenantId tenantId) {
        if (invoice.getCustomerId() != null) {
            return crmFacade.findCustomerById(tenantId, invoice.getCustomerId()).map(c -> c.name()).orElse("Customer");
        }
        return invoice.getWalkinClientName() != null ? invoice.getWalkinClientName() : "Client";
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
