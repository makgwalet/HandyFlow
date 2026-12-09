package za.co.handyflow.platform.debtcollection.application.internal;

import za.co.handyflow.platform.debtcollection.domain.model.CaseStatus;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Set;

/** Pure checks for asking for, and approving, a write-off. Each returns a sentence for the person, or null when fine. */
public final class WriteOffApprovalRules {

    private WriteOffApprovalRules() {}

    public static final int MIN_REASON = 5;
    private static final Set<CaseStatus> FINISHED = EnumSet.of(CaseStatus.CLOSED, CaseStatus.WRITTEN_OFF);

    public static String requestProblem(CaseStatus status, BigDecimal amount, BigDecimal outstanding, String reason) {
        if (status == null || FINISHED.contains(status)) return "This case is already finished, so it cannot be written off.";
        if (amount == null || amount.signum() <= 0) return "Enter the amount to write off (more than zero).";
        if (amount.scale() > 2) return "The amount can have at most two decimals.";
        if (outstanding != null && amount.compareTo(outstanding) > 0) return "The write-off cannot be more than the amount outstanding.";
        if (reason == null || reason.trim().length() < MIN_REASON) return "Give a reason of at least " + MIN_REASON + " characters.";
        return null;
    }

    /** Checked again at approval, because the case may have changed since the request was made. */
    public static String approvalProblem(String requestStatus, CaseStatus caseStatus, BigDecimal amount, BigDecimal outstanding) {
        if (!"PENDING".equals(requestStatus)) return "This request is already " + (requestStatus == null ? "decided" : requestStatus) + ".";
        if (caseStatus == null || FINISHED.contains(caseStatus)) return "The case has been closed or written off since this was requested.";
        if (outstanding != null && amount != null && amount.compareTo(outstanding) > 0) return "The case now owes less than the amount to write off. Reject this request and ask again.";
        return null;
    }

    public static String rejectProblem(String requestStatus, String note) {
        if (!"PENDING".equals(requestStatus)) return "This request is already " + (requestStatus == null ? "decided" : requestStatus) + ".";
        if (note == null || note.trim().length() < MIN_REASON) return "Give a reason for declining (at least " + MIN_REASON + " characters).";
        return null;
    }
}
