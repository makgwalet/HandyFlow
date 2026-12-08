package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.UUID;

/**
 * Rules for asking to change an annual plan that is already approved (V1131). Pure logic, no database.
 * <ul>
 *   <li>A draft plan is edited directly. Once the plan is approved or active, entries are added or changed only through a request that a
 *       different approver accepts. A closed plan cannot change at all.</li>
 *   <li>The reason is 10 to 300 characters, like every other change to an approved plan.</li>
 *   <li>A change request must change something: a changed entry needs at least one new value that differs from the current one.</li>
 *   <li>The person who asked cannot approve it unless they record a reason (the same exception as for risk overrides).</li>
 * </ul>
 */
public final class PlanChangeRequestRules {
    private PlanChangeRequestRules() {}

    public static final String DIRECT_CODE = "SECOND_PERSON_REQUIRED", INVALID_CODE = "INVALID_PLAN_CHANGE";

    /** Null when the plan may be edited directly (a draft); otherwise why it may not. */
    public static String directChangeProblem(String planStatus) {
        return "DRAFT".equals(planStatus) ? null
                : "This plan is approved, so its entries cannot be changed directly. Ask for the change with a reason; a different approver will accept or reject it.";
    }

    /** Problems with a request, or null. {@code current*} are the entry's present values (ignored for an addition). */
    public static String requestProblem(String planStatus, String changeType, Integer quarter, String status, String rationale, String reason,
                                        Integer currentQuarter, String currentStatus, String currentRationale) {
        String lock = PlanChangeRules.lockProblem(planStatus);
        if (lock != null) return lock;
        if ("DRAFT".equals(planStatus)) return "This plan is still a draft. Change it directly.";
        String bad = PlanChangeRules.statusProblem(status);
        if (bad == null) bad = PlanChangeRules.quarterProblem(quarter);
        if (bad != null) return bad;
        String clean = reason == null ? "" : reason.trim();
        if (clean.length() < PlanChangeRules.MIN_REASON || clean.length() > PlanChangeRules.MAX_REASON)
            return "The reason must be " + PlanChangeRules.MIN_REASON + " to " + PlanChangeRules.MAX_REASON + " characters.";
        if ("CHANGE_ENTRY".equals(changeType)) {
            boolean same = (quarter == null || quarter.equals(currentQuarter))
                    && (status == null || status.equals(currentStatus))
                    && (rationale == null || rationale.equals(currentRationale));
            if (same) return "Nothing is different from the entry as it is now.";
        } else if (!"ADD_ENTRY".equals(changeType)) return "The change must be ADD_ENTRY or CHANGE_ENTRY.";
        return null;
    }

    public static OverrideRequestRules.Decision approval(UUID requestedBy, UUID approver, String note) {
        return OverrideRequestRules.approval(requestedBy, approver, note);
    }

    public static String rejectProblem(String note) { return OverrideRequestRules.rejectProblem(note); }
}
