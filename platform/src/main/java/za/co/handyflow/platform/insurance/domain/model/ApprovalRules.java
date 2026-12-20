package za.co.handyflow.platform.insurance.domain.model;

import java.math.BigDecimal;

/** Pure rules for the second-person approval of cancelling a policy and lowering its sum insured. */
public final class ApprovalRules {
    private ApprovalRules() {}

    public static final String CANCEL = "CANCEL";
    public static final String LOWER_SUM = "LOWER_SUM";
    public static final String PENDING = "PENDING", APPROVED = "APPROVED", REJECTED = "REJECTED", WITHDRAWN = "WITHDRAWN";

    /** True when the new sum is lower than the current one. A missing figure on either side never counts as lowering. */
    public static boolean lowersSum(BigDecimal current, BigDecimal proposed) {
        return current != null && proposed != null && proposed.compareTo(current) < 0;
    }

    /** First problem with a request to cancel or to lower the sum, or null. */
    public static String requestProblem(String kind, String reason, BigDecimal currentSum, BigDecimal newSum) {
        if (CANCEL.equals(kind)) {
            if (reason == null || reason.trim().length() < 3) return "Say why the policy is being cancelled, so the approver can decide";
            return null;
        }
        if (LOWER_SUM.equals(kind)) {
            if (newSum == null) return "Enter the new sum insured";
            if (newSum.signum() < 0) return "The sum insured cannot be negative";
            if (!lowersSum(currentSum, newSum)) return "The new sum insured is not lower than the current one";
            return null;
        }
        return "Unknown kind of request";
    }

    /** Null when a request in this status can still be decided. */
    public static String decisionProblem(String status) {
        return PENDING.equals(status) ? null : "This request has already been " + (status == null ? "closed" : status.toLowerCase()) + ".";
    }

    public static String rejectProblem(String note) {
        return note == null || note.trim().length() < 3 ? "Say why you are refusing this, so the person who asked knows" : null;
    }

    /** One line for lists and the policy history. */
    public static String summary(String kind, BigDecimal currentSum, BigDecimal newSum) {
        if (CANCEL.equals(kind)) return "Cancel the policy";
        return "Lower the sum insured from " + plain(currentSum) + " to " + plain(newSum);
    }

    private static String plain(BigDecimal v) { return v == null ? "none" : "R" + v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(); }
}
