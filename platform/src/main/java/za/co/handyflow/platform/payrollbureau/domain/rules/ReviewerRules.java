package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.util.UUID;

/** Who may approve a pay run once the client has an assigned reviewer. */
public final class ReviewerRules {
    private ReviewerRules() {}

    /**
     * Null when the approval is allowed, otherwise the reason it is refused. With no reviewer assigned the older rule alone
     * applies (see {@link RunLifecycleRules#approvalProblem}); with one assigned only that person, or a bureau administrator, may approve.
     */
    public static String approvalProblem(UUID reviewerUserId, UUID approverUserId, boolean approverIsAdmin) {
        if (reviewerUserId == null || approverIsAdmin) return null;
        if (reviewerUserId.equals(approverUserId)) return null;
        return "Only this client's assigned reviewer, or a bureau administrator, can approve its pay runs.";
    }
}
