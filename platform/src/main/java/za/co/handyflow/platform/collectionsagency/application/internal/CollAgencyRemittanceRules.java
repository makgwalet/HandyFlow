package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.util.UUID;

/** Pure rules for the two-person remittance flow. */
public final class CollAgencyRemittanceRules {

    private CollAgencyRemittanceRules() {}

    public static String requestProblem(BigDecimal trustBalance) {
        if (trustBalance == null || trustBalance.signum() <= 0) {
            return "No trust balance is currently held for this client, so there is nothing to remit.";
        }
        return null;
    }

    /** Why a pending request cannot be approved now, or null when it can. */
    public static String approvalProblem(String status, UUID requestedBy, UUID approver, boolean selfApprovalAllowed,
                                         String selfApprovalReason, String paymentReference,
                                         BigDecimal expectedAmount, BigDecimal currentTrustBalance) {
        if (!"PENDING".equals(status)) return "This request is already " + status + ".";
        if (paymentReference == null || paymentReference.isBlank()) {
            return "The bank payment reference is required to approve a remittance.";
        }
        boolean same = requestedBy != null && requestedBy.equals(approver);
        if (same) {
            if (!selfApprovalAllowed) return "A different person must approve this remittance.";
            if (selfApprovalReason == null || selfApprovalReason.isBlank()) {
                return "Self-approval needs a recorded reason.";
            }
        }
        if (expectedAmount == null || currentTrustBalance == null || expectedAmount.compareTo(currentTrustBalance) != 0) {
            return "The amount held for this client has changed since the request (was R" + expectedAmount
                    + ", now R" + currentTrustBalance + "). Reject this request and raise a new one.";
        }
        return null;
    }
}
