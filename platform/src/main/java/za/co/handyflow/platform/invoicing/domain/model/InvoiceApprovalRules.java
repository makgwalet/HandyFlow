package za.co.handyflow.platform.invoicing.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Approval before a large invoice is issued. From the company's amount upwards a draft needs someone else to approve it;
 * the approval is for the total it was given at, so changing the invoice afterwards asks again. Pure.
 */
public final class InvoiceApprovalRules {
    private InvoiceApprovalRules() {}

    public enum Action { ISSUE, REQUEST, WAIT }

    /** Largest limit a company can set. */
    public static final BigDecimal MAX_THRESHOLD = new BigDecimal("999999999.99");

    /**
     * What to do when someone presses Issue.
     * @param threshold   the company's limit, null for none
     * @param total       the invoice total now
     * @param status      the request on file (PENDING, APPROVED, REJECTED) or null
     * @param approvedFor the total an APPROVED request was for
     */
    public static Action onIssue(BigDecimal threshold, BigDecimal total, String status, BigDecimal approvedFor) {
        if (!needsApproval(threshold, total)) return Action.ISSUE;
        if ("APPROVED".equals(status) && approvedFor != null && approvedFor.compareTo(total) == 0) return Action.ISSUE;
        if ("PENDING".equals(status) && approvedFor != null && approvedFor.compareTo(total) == 0) return Action.WAIT;
        return Action.REQUEST;
    }

    public static boolean needsApproval(BigDecimal threshold, BigDecimal total) {
        return threshold != null && total != null && total.compareTo(threshold) >= 0;
    }

    /** The message for the person when the limit cannot be saved, or null. Null means "no limit". */
    public static String thresholdProblem(BigDecimal threshold) {
        if (threshold == null) return null;
        if (threshold.signum() <= 0) return "The amount must be more than 0, or left empty for no approval";
        if (threshold.scale() > 2 && threshold.stripTrailingZeros().scale() > 2) return "Use at most two decimals";
        if (threshold.compareTo(MAX_THRESHOLD) > 0) return "That amount is too large";
        return null;
    }

    /** The message when this approval or rejection is not allowed, or null. */
    public static String decisionProblem(String status, UUID requestedBy, UUID decidedBy, long otherApprovers) {
        if (!"PENDING".equals(status)) return "This invoice is not waiting for approval";
        if (requestedBy != null && requestedBy.equals(decidedBy) && otherApprovers > 0)
            return "You asked for this approval, so someone else has to give it";
        return null;
    }

    public static String rejectionProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Say why the invoice is not approved (at least 5 characters)" : null;
    }

    public static String waitingMessage(BigDecimal threshold) {
        return "Invoices from R " + String.format(java.util.Locale.US, "%,.2f", threshold) + " need someone else to approve them before they are issued. It has been sent for approval.";
    }
}
