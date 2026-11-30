package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.LocalDate;
import java.util.Map;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import java.util.UUID;

/**
 * The invoice as a PDF, or as the same page in HTML for the web preview.
 * The layout lives in {@code resources/documents/invoice.html}; the wording and sums in
 * {@link InvoiceDocumentModel}. This class only gathers the data.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoicePdfService {

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    private java.time.ZoneId zone(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId); }

    private LocalDate today(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId); }

    private final InvoiceRepository        invoiceRepository;
    private final TenantFacade             tenantFacade;
    private final CrmFacade                crmFacade;
    private final DocumentRenderer         renderer;
    private final DocumentBrandingProvider brandingProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CustomFieldService customFieldService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CurrencyService currencyService;

    @Transactional(readOnly = true)
    public byte[] generateInvoicePdf(UUID invoiceId, TenantId tenantId) {
        Map<String, Object> model = model(invoiceId, tenantId);
        byte[] pdf = renderer.pdf("invoice", model);
        log.info("Generated PDF invoice={} tenant={} bytes={}", invoiceId, tenantId, pdf.length);
        return pdf;
    }

    /** The same document as HTML, for the invoice page's preview. */
    @Transactional(readOnly = true)
    public String generateInvoiceHtml(UUID invoiceId, TenantId tenantId) {
        return renderer.html("invoice", model(invoiceId, tenantId));
    }

    private Map<String, Object> model(UUID invoiceId, TenantId tenantId) {
        Invoice invoice = invoiceRepository
                .findActiveByIdWithLineItems(tenantId, invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", invoiceId.toString()));
        TenantDetails tenant = tenantFacade
                .findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));

        LocalDate issueDate = invoice.getIssuedAt() != null
                ? invoice.getIssuedAt().atZone(zone(tenantId)).toLocalDate()
                : today(tenantId);

        InvoiceFacts facts = facts(invoice);
        if (customFieldService != null)
            facts = facts.withNotes(CustomFieldRules.withPrinted(facts.notes(), customFieldService.printLines(tenantId, "INVOICE", invoiceId)));
        String foreign = currencyService == null ? null : currencyService.currencyOf("invoices", invoiceId, tenantId);
        java.math.BigDecimal rate = foreign == null ? null : currencyService.rateOf("invoices", invoiceId, tenantId);
        InvoiceDocumentModel doc;
        if (foreign != null && rate != null) {
            var baseFacts = facts;
            var foreignFacts = CurrencyRules.toForeign(baseFacts,
                    invoice.getLineItems().stream().map(l -> l.getForeignUnitPrice()).toList(), rate)
                    .withNotes(CustomFieldRules.withPrinted(baseFacts.notes(), java.util.List.of(
                            CurrencyRules.note(foreign, rate, baseFacts.total(), baseFacts.vatTotal()))));
            doc = DocumentFormat.inCurrency(foreign, () -> InvoiceDocumentModel.build(
                    foreignFacts, tenant, customer(invoice, tenantId), issueDate, invoice.getDueDate()));
        } else {
            doc = InvoiceDocumentModel.build(
                    facts, tenant, customer(invoice, tenantId), issueDate, invoice.getDueDate());
        }
        return Map.of("doc", doc, "brand", brandingProvider.forTenant(tenant, tenantId));
    }

    private CustomerSummary customer(Invoice invoice, TenantId tenantId) {
        if (invoice.getCustomerId() == null) return null;
        try {
            return crmFacade.findCustomerById(tenantId, invoice.getCustomerId()).orElse(null);
        } catch (Exception e) {
            log.warn("Customer lookup failed for invoice {}: {}", invoice.getId(), e.getMessage());
            return null;
        }
    }

    static InvoiceFacts facts(Invoice i) {
        return new InvoiceFacts(i.getCustomerId(), i.getInvoiceNumber(), i.getStatus(), i.getTitle(), i.getNotes(),
                i.getSubtotal(), i.getVatTotal(), i.getTotal(),
                i.getAmountPaid(), i.getCreditedAmount(), i.getWrittenOffAmount(), i.getBalanceDue(),
                i.getWalkinClientName(), i.getWalkinClientEmail(), i.getWalkinClientPhone(),
                i.getLineItems().stream()
                        .map(l -> new InvoiceFacts.Item(l.getDescription(), l.getUnit(), l.getQuantity(), l.getUnitPrice(),
                                l.getVatRate(), l.getLineTotal(), l.getVatAmount(), l.getDiscountPercent()))
                        .toList(),
                i.getCustomerReference(), i.getWalkinClientAddress(), i.getWalkinClientVatNumber());
    }
}
