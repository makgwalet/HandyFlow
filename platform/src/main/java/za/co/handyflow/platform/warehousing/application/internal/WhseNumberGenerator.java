package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;

/**
 * Client invoices have one series for the company (V1552). Each client had its own before, so the first invoice of a second client was WHI00001 again and the database refused it
 * (uq_whse_invoice_number).
 */
@Component
@RequiredArgsConstructor
public class WhseNumberGenerator {

    private static final String MANIFEST_SEQUENCE = "WAREHOUSING_MANIFEST";

    private final TenantSequenceService sequenceService;
    private final TenantNumberingFacade numbering;

    /** Dispatch manifests number per warehouse: MAN00001, MAN00002, ... */
    public String nextManifestNumber(TenantId tenantId) {
        return "MAN" + String.format("%05d", sequenceService.nextValue(tenantId, MANIFEST_SEQUENCE));
    }

    public String nextInvoiceNumber(TenantId tenantId) { return numbering.next(tenantId, "WAREHOUSING_INVOICE", "WHI"); }
}
