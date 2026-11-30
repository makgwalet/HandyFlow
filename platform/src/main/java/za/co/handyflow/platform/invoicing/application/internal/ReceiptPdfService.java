package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A payment receipt: one payment event against an invoice, separate from the tax invoice.
 * Layout is {@code resources/documents/receipt.html}; wording and sums are in {@link ReceiptDocumentModel}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceiptPdfService {

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    private java.time.ZoneId zone(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId); }

    private final InvoiceRepository        invoiceRepository;
    private final TenantFacade             tenantFacade;
    private final CrmFacade                crmFacade;
    private final DocumentRenderer         renderer;
    private final DocumentBrandingProvider brandingProvider;

    @Transactional(readOnly = true)
    public byte[] generateReceiptPdf(UUID invoiceId, TenantId tenantId,
                                     BigDecimal amountPaid, Instant paidAt,
                                     String paymentMethod, String reference) {
        Invoice invoice = invoiceRepository.findActiveByIdWithLineItems(tenantId, invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", invoiceId.toString()));
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));

        CustomerSummary customer = null;
        if (invoice.getCustomerId() != null) {
            try {
                customer = crmFacade.findCustomerById(tenantId, invoice.getCustomerId()).orElse(null);
            } catch (Exception e) {
                log.warn("Customer lookup failed for receipt on invoice {}: {}", invoiceId, e.getMessage());
            }
        }

        var doc = ReceiptDocumentModel.build(InvoicePdfService.facts(invoice), tenant, customer, amountPaid,
                paidAt.atZone(zone(tenantId)).toLocalDate(), paymentMethod, reference);
        return renderer.pdf("receipt", Map.of("doc", doc, "brand", brandingProvider.forTenant(tenant, tenantId)));
    }
}
