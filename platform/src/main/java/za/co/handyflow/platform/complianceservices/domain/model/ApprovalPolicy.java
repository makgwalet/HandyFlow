package za.co.handyflow.platform.complianceservices.domain.model;

import java.util.UUID;

/**
 * Who may approve, in plain rules with no database. Two things are checked: whether the approver's level is high enough for the
 * quote, and (when the practice has switched on strict approval) that nobody approves work they wrote or sent themselves.
 */
public final class ApprovalPolicy {

    private ApprovalPolicy() {}

    /**
     * A quote that needs the practice owner (a discount above the manager limit, or one that needs an exception) cannot be approved by a manager.
     * {@code ownerLevel} is true for the people who hold the Compliance Services administrator permission.
     * Returns null when this person may approve.
     */
    public static String levelProblem(String requiredApprover, boolean ownerLevel) {
        if (ownerLevel) return null;
        if ("PRACTICE_OWNER".equals(requiredApprover) || "PRACTICE_OWNER_WITH_EXCEPTION".equals(requiredApprover)) {
            return "This needs the practice owner's approval. A manager can approve discounts only up to the manager limit.";
        }
        return null;
    }

    /** When strict, the reviewer must be someone other than the people who wrote or sent it. Null when fine. */
    public static String selfApprovalProblem(boolean strict, UUID reviewer, UUID... makers) {
        if (!strict || reviewer == null) return null;
        for (UUID m : makers) if (reviewer.equals(m)) return "This practice does not let people approve their own work. Ask someone else to approve it.";
        return null;
    }
}
