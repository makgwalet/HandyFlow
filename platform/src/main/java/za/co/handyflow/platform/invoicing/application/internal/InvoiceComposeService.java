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
    private final CustomerMailer mailer;

    /** Optional so the constructor other code and tests use is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CatalogueSaleCheck saleCheck;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BranchService branchService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CurrencyService currencyService;

    @Transactional
    public InvoiceResponse create(TenantId tenantId, InvoiceDocumentRequest req) {
        check(tenantId, req);
        BranchService.Picked branch = branchService == null ? null
                : branchService.resolveForCreate(tenantId, za.co.handyflow.platform.shared.TenantContext.getCurrentUserId(), req.branchId());
        Invoice invoice = Invoice.createDraft(tenantId, req.customerId(),
                branch == null ? invoiceNumberGenerator.next(tenantId) : invoiceNumberGenerator.next(tenantId, branch.code()),
                req.title().trim(), null, null);
        fill(invoice, tenantId, req);
        invoiceRepo.save(invoice);
        if (branch != null) branchService.stamp("invoices", invoice.getId(), tenantId, branch.id());
        if (currencyService != null) currencyService.stamp("invoices", invoice.getId(), tenantId, req.currency(), req.exchangeRate());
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
        if (currencyService != null) currencyService.stamp("invoices", invoice.getId(), tenantId, req.currency(), req.exchangeRate());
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
        String company = mailer.companyName(tenantId).orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));
        byte[] pdf = invoicePdfService.generateInvoicePdf(invoice.getId(), tenantId);
        String due = invoice.getDueDate() == null ? "On receipt" : invoice.getDueDate().format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH));
        try {
            mailer.sendNow(tenantId, EmailOutboxService.DocRef.invoice(invoice.getId(), "INVOICE"), email,
                    "Invoice " + invoice.getInvoiceNumber() + " from " + company,
                    InvoiceEmails.invoiceSent(company, clientName, invoice.getInvoiceNumber(), DocumentRules.money(invoice.getTotal()), due),
                    List.of(new EmailService.Attachment(invoice.getInvoiceNumber() + ".pdf", pdf, "application/pdf")));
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
        if (problem == null) problem = CurrencyRules.problem(req.currency(), req.exchangeRate());
        if (problem == null && saleCheck != null) problem = saleCheck.problem(tenantId, req.lines(), !CurrencyRules.isBase(req.currency()));
        if (problem != null) throw new IllegalArgumentException(problem);
        if (req.customerId() != null && !crmFacade.customerExists(tenantId, req.customerId())) {
            throw new ResourceNotFoundException("Customer", req.customerId().toString());
        }
        za.co.handyflow.platform.crm.CustomerGate.requireNotBlocked(crmFacade, tenantId, req.customerId());
    }

    private void fill(Invoice invoice, TenantId tenantId, InvoiceDocumentRequest req) {
        invoice.editDraft(req.customerId(), req.title().trim(), blankToNull(req.notes()),
                blankToNull(req.walkinClientName()), blankToNull(req.walkinClientEmail()), blankToNull(req.walkinClientPhone()));
        invoice.setCustomerReference(req.customerReference());
        invoice.setWalkinClientAddress(req.walkinClientAddress());
        List<AddLineItemRequest> lines = req.lines();
        for (int i = 0; i < lines.size(); i++) {
            AddLineItemRequest l = lines.get(i);
            invoice.addLineItem(CurrencyRules.isBase(req.currency())
                    ? InvoiceLineItem.create(invoice, tenantId, l.catalogueItemId(), l.description().trim(), l.unit().trim(),
                            l.quantity(), l.unitPrice(), vatPolicy.rateFor(tenantId, l), i, l.discountPercent())
                    : InvoiceLineItem.createForeign(invoice, tenantId, l.catalogueItemId(), l.description().trim(), l.unit().trim(),
                            l.quantity(), l.unitPrice(), vatPolicy.rateFor(tenantId, l), i, l.discountPercent(), req.exchangeRate()));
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
