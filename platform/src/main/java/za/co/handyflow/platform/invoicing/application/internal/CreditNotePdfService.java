package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.invoicing.domain.model.CreditNote;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.repository.CreditNoteRepository;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * A standalone credit note: one correction event against an invoice, not a restatement of its lines.
 * Layout is {@code resources/documents/credit-note.html}; wording and sums are in {@link CreditNoteDocumentModel}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CreditNotePdfService {

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    private java.time.ZoneId zone(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId); }

    private final CreditNoteRepository     creditNoteRepo;
    private final InvoiceRepository        invoiceRepo;
    private final TenantFacade             tenantFacade;
    private final CrmFacade                crmFacade;
    private final DocumentRenderer         renderer;
    private final DocumentBrandingProvider brandingProvider;

    @Transactional(readOnly = true)
    public byte[] generateCreditNotePdf(UUID creditNoteId, TenantId tenantId) {
        return renderer.pdf("credit-note", model(creditNoteId, tenantId));
    }

    @Transactional(readOnly = true)
    public String generateCreditNoteHtml(UUID creditNoteId, TenantId tenantId) {
        return renderer.html("credit-note", model(creditNoteId, tenantId));
    }

    private Map<String, Object> model(UUID creditNoteId, TenantId tenantId) {
        CreditNote cn = creditNoteRepo.findActiveById(tenantId, creditNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("CreditNote", creditNoteId.toString()));
        Invoice invoice = invoiceRepo.findActiveByIdWithLineItems(tenantId, cn.getInvoiceId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", cn.getInvoiceId().toString()));
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));

        CustomerSummary customer = null;
        if (invoice.getCustomerId() != null) {
            try {
                customer = crmFacade.findCustomerById(tenantId, invoice.getCustomerId()).orElse(null);
            } catch (Exception e) {
                log.warn("Customer lookup failed for credit note {}: {}", creditNoteId, e.getMessage());
            }
        }

        LocalDate creditDate = cn.getIssuedAt() != null ? cn.getIssuedAt().atZone(zone(tenantId)).toLocalDate() : null;
        LocalDate invoiceDate = invoice.getIssuedAt() != null ? invoice.getIssuedAt().atZone(zone(tenantId)).toLocalDate() : null;
        boolean issued = cn.getIssuedAt() != null && "ISSUED".equals(cn.getStatus());

        var facts = new CreditNoteDocumentModel.Facts(cn.getCreditNoteNumber(), issued, cn.getReason(), cn.getDescription(),
                cn.getSubtotal(), cn.getVatTotal(), cn.getTotal());
        var doc = CreditNoteDocumentModel.build(facts, InvoicePdfService.facts(invoice), tenant, customer, creditDate, invoiceDate);
        return Map.of("doc", doc, "brand", brandingProvider.forTenant(tenant, tenantId));
    }
}
