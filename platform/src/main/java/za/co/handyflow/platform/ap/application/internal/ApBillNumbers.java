package za.co.handyflow.platform.ap.application.internal;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.ap.domain.model.ApBill;
import za.co.handyflow.platform.ap.domain.repository.ApBillRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** One bill number per supplier in a company, ignoring capitals and spaces; the database holds the same rule (V1549). Asked first so that the person reads which bill it is. */
public final class ApBillNumbers {

    private ApBillNumbers() {}

    /** @param self the bill that is being changed, or null for a new one */
    public static void requireFree(ApBillRepository bills, TenantId tenant, String supplier, String number, UUID self) {
        if (supplier == null || number == null) return;
        for (ApBill b : bills.findLiveWithNumber(tenant, supplier, number)) if (!b.getId().equals(self)) throw taken(b.getSupplierName(), b.getBillNumber(), b.getStatus());
    }

    static HandyFlowException taken(String supplier, String number, String status) {
        return new HandyFlowException("Bill " + number + " from " + supplier + " is already here" + (status == null ? "" : " (" + status.toLowerCase().replace('_', ' ') + ")")
                + ". Use the supplier's own number for this bill, or cancel the other one first", HttpStatus.CONFLICT, "DUPLICATE_BILL");
    }
}
