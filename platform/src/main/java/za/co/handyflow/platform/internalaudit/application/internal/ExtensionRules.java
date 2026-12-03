package za.co.handyflow.platform.internalaudit.application.internal;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Rules for moving the due date of an action plan. Pure logic, no database.
 * <ul>
 *   <li>Only an action still to do (OPEN) can be extended. The new date must be later than the current one and still in the future.</li>
 *   <li>The reason is 10 to 500 characters.</li>
 *   <li>Whoever asked for the extension, and the action's owner, cannot approve it, unless an audit administrator records a reason
 *       (a one-person team has no one else). The exception is written to the audit trail.</li>
 *   <li>From the third extension on, only an audit administrator (the head of audit) can approve.</li>
 * </ul>
 */
public final class ExtensionRules {
    private ExtensionRules() {}

    public static final int MIN_REASON = 10, MAX_REASON = 500, MIN_NOTE = 10, MAX_NOTE = 500, HEAD_OF_AUDIT_FROM = 2;
    public static final String INVALID_CODE = "INVALID_EXTENSION", SEPARATION_CODE = "SEGREGATION_OF_DUTIES", HEAD_CODE = "HEAD_OF_AUDIT_REQUIRED";

    public static String requestProblem(String actionStatus, LocalDate currentDue, LocalDate requestedDue, String reason, LocalDate today) {
        if (!"OPEN".equals(actionStatus)) return "Only an action that is still to do can be extended.";
        if (requestedDue == null) return "Give the new due date.";
        if (!requestedDue.isAfter(currentDue)) return "The new due date must be later than the current due date (" + currentDue + ").";
        if (!requestedDue.isAfter(today)) return "The new due date must be in the future.";
        String clean = reason == null ? "" : reason.trim();
        if (clean.length() < MIN_REASON || clean.length() > MAX_REASON) return "The reason must be " + MIN_REASON + " to " + MAX_REASON + " characters.";
        return null;
    }

    /** True when this extension needs the head of audit: two have already been approved. */
    public static boolean requiresHeadOfAudit(int extensionsAlreadyApproved) {
        return extensionsAlreadyApproved >= HEAD_OF_AUDIT_FROM;
    }

    /** allowed: may go ahead. waived: only because of a recorded exception. message and code: why not. */
    public record Decision(boolean allowed, boolean waived, String message, String code) {
        static Decision ok() { return new Decision(true, false, null, null); }
        static Decision waivedOk() { return new Decision(true, true, null, null); }
        static Decision refused(String m, String c) { return new Decision(false, false, m, c); }
    }

    public static Decision approval(UUID requestedBy, UUID actionOwner, UUID approver, boolean approverIsAdmin, boolean needsHeadOfAudit, String note) {
        if (needsHeadOfAudit && !approverIsAdmin)
            return Decision.refused("This action has already been extended " + HEAD_OF_AUDIT_FROM + " times. Only the head of audit (an audit administrator) can approve another extension.", HEAD_CODE);
        boolean conflicted = approver != null && (approver.equals(requestedBy) || approver.equals(actionOwner));
        if (!conflicted) return Decision.ok();
        String clean = note == null ? "" : note.trim();
        if (!approverIsAdmin)
            return Decision.refused("You asked for this extension or own the action, so someone else must approve it.", SEPARATION_CODE);
        if (clean.length() < MIN_NOTE || clean.length() > MAX_NOTE)
            return Decision.refused("You asked for this extension or own the action. A one-person team can approve it by giving a reason of " + MIN_NOTE + " to " + MAX_NOTE + " characters.", SEPARATION_CODE);
        return Decision.waivedOk();
    }

    /** Rejecting needs a note so the requester knows why. */
    public static String rejectProblem(String note) {
        String clean = note == null ? "" : note.trim();
        return clean.length() < MIN_NOTE || clean.length() > MAX_NOTE ? "Say why the extension is rejected (" + MIN_NOTE + " to " + MAX_NOTE + " characters)." : null;
    }

    /** Only the owner of the action or an audit manager may ask. */
    public static boolean mayRequest(UUID user, UUID actionOwner, boolean isManager) {
        return isManager || (user != null && user.equals(actionOwner));
    }
}
