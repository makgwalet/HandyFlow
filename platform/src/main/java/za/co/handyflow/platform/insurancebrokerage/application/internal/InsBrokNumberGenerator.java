package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokCreditNoteRules;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;


/**
 * Policy numbers are tenant-wide (a brokerage's own internal reference —
 * distinct from the insurer's own policy number captured at bind()).
 * Commission invoice numbers are one running number per company (IB_INV). Before patch 0841 they were counted per client, so two
 * clients could hold the same number; migration V1378 sets the company sequence to the highest number already issued, so new
 * numbers continue after it. Invoices already issued keep their numbers.
 */
@Component
@RequiredArgsConstructor
public class InsBrokNumberGenerator {

    private static final String POLICY_SEQUENCE = "IB_POLICY";
    private static final String INVOICE_SEQUENCE = "IB_INV";

    private final TenantSequenceService sequenceService;

    public String nextPolicyReference(TenantId tenantId) {
        long next = sequenceService.nextValue(tenantId, POLICY_SEQUENCE);
        return "IB-POL-%05d".formatted(next);
    }

    /** One running number per company for credit notes: IB-CN-00001, IB-CN-00002, and so on. */
    public String nextCreditNoteNumber(TenantId tenantId) {
        return InsBrokCreditNoteRules.number(sequenceService.nextValue(tenantId, "IB_CN"));
    }

    public String nextCommissionInvoiceNumber(TenantId tenantId) {
        return InsBrokRules.commissionInvoiceNumber(sequenceService.nextValue(tenantId, INVOICE_SEQUENCE));
    }
}
