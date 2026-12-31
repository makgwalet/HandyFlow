package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Commission invoice numbers: one series for the whole agency (V1550). Each creditor client had its own before, so the first invoice of a second client was CI00001 again; the
 * database refused it (uq_collagency_invoice_number), and with it that client's whole remittance.
 */
@Component
@RequiredArgsConstructor
public class CollAgencyNumberGenerator {

    private final TenantNumberingFacade numbering;

    public String nextCommissionInvoiceNumber(TenantId tenantId) { return numbering.next(tenantId, "COLLECTIONSAGENCY_INVOICE", "CI"); }
}
