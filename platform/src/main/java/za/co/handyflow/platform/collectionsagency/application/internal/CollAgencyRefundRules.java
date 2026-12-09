package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.util.UUID;

/** Pure rules for refunding money a debtor paid above what they owed. */
public final class CollAgencyRefundRules {

    public static final int MIN_REASON = 5;

    private CollAgencyRefundRules() {}

    /** Why a refund cannot be requested now, or null. The refund cannot exceed the overpaid amount, nor what is held in trust for the client. */
    public static String requestProblem(BigDecimal amount, BigDecimal overpaid, BigDecimal trustBalance, String reason) {
        if (amount == null || amount.signum() <= 0) return "Enter the amount to refund (more than zero).";
        if (overpaid == null || overpaid.signum() <= 0) return "This debtor has no overpaid amount to refund.";
        if (amount.compareTo(overpaid) > 0) return "The refund cannot be more than the overpaid amount (R" + overpaid + ").";
        if (trustBalance == null || amount.compareTo(trustBalance) > 0) {
            return "Only R" + (trustBalance == null ? "0" : trustBalance) + " is held in trust for this client, so R" + amount + " cannot be refunded from it.";
        }
        if (reason == null || reason.trim().length() < MIN_REASON) return "Give a reason of at least " + MIN_REASON + " characters.";
        return null;
    }

    /** Why a waiting refund cannot be approved now, or null. The money and the overpaid amount are checked again, because they can change after the request. */
    public static String approvalProblem(String status, UUID requestedBy, UUID approver, boolean selfApprovalAllowed, String selfApprovalReason,
                                         String paymentReference, BigDecimal amount, BigDecimal overpaidNow, BigDecimal trustBalanceNow) {
        if (!"PENDING".equals(status)) return "This request is already " + status + ".";
        if (paymentReference == null || paymentReference.isBlank()) return "The bank payment reference is required to approve a refund.";
        if (requestedBy != null && requestedBy.equals(approver)) {
            if (!selfApprovalAllowed) return "A different person must approve this refund.";
            if (selfApprovalReason == null || selfApprovalReason.isBlank()) return "Self-approval needs a recorded reason.";
        }
        if (overpaidNow == null || amount.compareTo(overpaidNow) > 0) {
            return "The overpaid amount on this account has changed since the request (now R" + (overpaidNow == null ? "0" : overpaidNow) + "). Decline this request and raise a new one.";
        }
        if (trustBalanceNow == null || amount.compareTo(trustBalanceNow) > 0) {
            return "The amount held in trust for this client has changed since the request (now R" + (trustBalanceNow == null ? "0" : trustBalanceNow) + "). Decline this request and raise a new one.";
        }
        return null;
    }
}
