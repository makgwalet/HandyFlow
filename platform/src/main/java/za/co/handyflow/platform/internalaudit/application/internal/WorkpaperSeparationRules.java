package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.UUID;

/**
 * Who may review and sign off a workpaper file. The person who prepared it cannot review it, and neither the preparer nor the reviewer can
 * sign it off. A one-person audit team has no one else, so an audit administrator may waive the rule with a written reason; the waiver is
 * never silent, the caller records it in the audit trail. Pure logic, no database.
 */
public final class WorkpaperSeparationRules {
    private WorkpaperSeparationRules() {}

    public static final String CODE = "SEGREGATION_OF_DUTIES";
    public static final int MIN_REASON = 10, MAX_REASON = 300;

    /** allowed: the step may go ahead. waived: it may, only because of a recorded exception. message: why not, when not allowed. */
    public record Decision(boolean allowed, boolean waived, String message) {
        static Decision allowedOk() { return new Decision(true, false, null); }
        static Decision waivedOk() { return new Decision(true, true, null); }
        static Decision refused(String m) { return new Decision(false, false, m); }
    }

    public static Decision check(String action, UUID actor, UUID preparedBy, UUID reviewedBy, boolean mayWaive, String reason) {
        String conflict = conflict(action, actor, preparedBy, reviewedBy);
        if (conflict == null) return Decision.allowedOk();
        String hint = " A one-person team can ask an audit administrator to record an exception with a reason.";
        String clean = reason == null ? "" : reason.trim();
        if (clean.isEmpty()) return Decision.refused(conflict + hint);
        if (!mayWaive) return Decision.refused(conflict + " Only an audit administrator can record an exception.");
        if (clean.length() < MIN_REASON || clean.length() > MAX_REASON)
            return Decision.refused("The reason for the exception must be " + MIN_REASON + " to " + MAX_REASON + " characters.");
        return Decision.waivedOk();
    }

    private static String conflict(String action, UUID actor, UUID preparedBy, UUID reviewedBy) {
        if (actor == null) return null;
        if ("REVIEW".equals(action) && actor.equals(preparedBy))
            return "You prepared this file. Someone else must review it.";
        if ("SIGN_OFF".equals(action) && actor.equals(preparedBy))
            return "You prepared this file. Someone else must sign it off.";
        if ("SIGN_OFF".equals(action) && actor.equals(reviewedBy))
            return "You reviewed this file. Someone else must sign it off.";
        return null;
    }
}
