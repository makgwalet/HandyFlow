package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.UUID;

/**
 * Separation rules for the annual audit plan and for risk overrides. Pure logic, no database.
 * <ul>
 *   <li>The person who created an annual plan cannot approve it, unless they record a reason (a one-person team has no one else).
 *       Approving already needs AUDIT_ADMIN, so the exception is available to every approver; it is written to the audit trail.</li>
 *   <li>Once an area is in an approved or active plan, changing its risk is changing the basis the plan was approved on. It can no longer be
 *       changed directly: it goes through a request that a different approver accepts (see {@link OverrideRequestRules}), and the change is
 *       recorded with the before and after values.</li>
 * </ul>
 */
public final class ApprovalSeparationRules {
    private ApprovalSeparationRules() {}

    public static final String PLAN_CODE = "SEGREGATION_OF_DUTIES", OVERRIDE_CODE = "SECOND_PERSON_REQUIRED";
    public static final int MIN_REASON = 10, MAX_REASON = 300;

    /** allowed: may go ahead. waived: only because of a recorded exception. message: why not. */
    public record Decision(boolean allowed, boolean waived, String message) {
        static Decision allowedOk() { return new Decision(true, false, null); }
        static Decision waivedOk() { return new Decision(true, true, null); }
        static Decision refused(String m) { return new Decision(false, false, m); }
    }

    public static Decision planApproval(UUID createdBy, UUID approver, String reason) {
        if (createdBy == null || approver == null || !approver.equals(createdBy)) return Decision.allowedOk();
        String clean = reason == null ? "" : reason.trim();
        if (clean.isEmpty())
            return Decision.refused("You created this plan, so someone else must approve it. A one-person team can approve it by giving a reason for the exception.");
        if (clean.length() < MIN_REASON || clean.length() > MAX_REASON)
            return Decision.refused("The reason for the exception must be " + MIN_REASON + " to " + MAX_REASON + " characters.");
        return Decision.waivedOk();
    }

    public static Decision overrideAfterApproval(boolean areaInApprovedPlan) {
        if (!areaInApprovedPlan) return Decision.allowedOk();
        return Decision.refused("This area is in an approved annual plan, so its risk cannot be changed directly. Ask for the change with a reason; a different approver will accept or reject it.");
    }
}
