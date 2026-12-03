package za.co.handyflow.platform.accountant.application.internal;

import java.util.UUID;

/**
 * Review controls on a workpaper file. Pure, so it is tested without Spring.
 * <p>
 * A file moves DRAFT, PREPARED, REVIEWED, SIGNED_OFF. The person who prepared it cannot review it, and cannot sign it
 * off, unless nobody else could do that step (a one-person practice); then it is allowed only with a written reason, and
 * the audit log says so. Marking reviewed needs the workpaper review permission. Signing off, and reopening a signed-off file, need the sign-off permission. Sending back a
 * reviewed or signed-off file needs a reason. Files prepared before this control (preparer unknown) are not blocked.
 */
public final class WorkpaperReviewRules {

    private WorkpaperReviewRules() {}

    public static final String DRAFT = "DRAFT", PREPARED = "PREPARED", REVIEWED = "REVIEWED", SIGNED_OFF = "SIGNED_OFF";
    public static final int MIN_REASON = 10, MAX_REASON = 300;

    public static final String INVALID_TRANSITION = "INVALID_TRANSITION", SEGREGATION_OF_DUTIES = "SEGREGATION_OF_DUTIES",
            SIGNOFF_PERMISSION_REQUIRED = "SIGNOFF_PERMISSION_REQUIRED", REASON_REQUIRED = "REASON_REQUIRED",
            FILE_LOCKED = "FILE_LOCKED", REVIEW_PERMISSION_REQUIRED = "REVIEW_PERMISSION_REQUIRED";

    /** {@code code} is null when the change may go ahead. {@code exception} is true when it goes ahead as a recorded exception. */
    public record Decision(String code, String message, boolean exception) {
        public boolean allowed() { return code == null; }
        static Decision ok() { return new Decision(null, null, false); }
        static Decision exceptionOk() { return new Decision(null, null, true); }
        static Decision no(String code, String message) { return new Decision(code, message, false); }
    }

    public static Decision check(String from, String to, UUID preparedBy, UUID actor, boolean canReview, boolean canSignOff,
                                 boolean otherReviewersExist, boolean otherSignersExist, String reason) {
        if (to == null) return Decision.no(INVALID_TRANSITION, "No status given");
        switch (to) {
            case PREPARED:
                if (!DRAFT.equals(from)) return invalid(from, "prepared");
                return Decision.ok();
            case REVIEWED:
                if (!canReview)
                    return Decision.no(REVIEW_PERMISSION_REQUIRED, "Only someone with the workpaper review permission can mark a file reviewed");
                if (!PREPARED.equals(from)) return invalid(from, "reviewed");
                return sameAsPreparer(preparedBy, actor, otherReviewersExist, reason, "review");
            case SIGNED_OFF:
                if (!canSignOff)
                    return Decision.no(SIGNOFF_PERMISSION_REQUIRED, "Only someone with the sign-off permission can sign off a file");
                if (!REVIEWED.equals(from)) return invalid(from, "signed off");
                return sameAsPreparer(preparedBy, actor, otherSignersExist, reason, "sign off");
            case DRAFT:
                return reopen(from, canSignOff, reason);
            default:
                return Decision.no(INVALID_TRANSITION, "Unknown status: " + to);
        }
    }

    private static Decision reopen(String from, boolean canSignOff, String reason) {
        if (DRAFT.equals(from)) return Decision.no(INVALID_TRANSITION, "This file is already in DRAFT, nothing to reopen");
        if (SIGNED_OFF.equals(from) && !canSignOff)
            return Decision.no(SIGNOFF_PERMISSION_REQUIRED, "Only someone with the sign-off permission can reopen a signed-off file");
        if (PREPARED.equals(from)) return Decision.ok();
        String p = reasonProblem(reason);
        return p == null ? Decision.ok() : Decision.no(REASON_REQUIRED, "Say why the file is being sent back. " + p);
    }

    private static Decision sameAsPreparer(UUID preparedBy, UUID actor, boolean othersExist, String reason, String verb) {
        if (preparedBy == null || !preparedBy.equals(actor)) return Decision.ok();
        if (othersExist)
            return Decision.no(SEGREGATION_OF_DUTIES, "You prepared this file. Someone else must " + verb + " it");
        String p = reasonProblem(reason);
        if (p != null)
            return Decision.no(REASON_REQUIRED, "You prepared this file and nobody else can " + verb
                    + " it. Give the reason for doing both, which will be recorded. " + p);
        return Decision.exceptionOk();
    }

    /** Null when the reason is acceptable. */
    public static String reasonProblem(String reason) {
        int n = reason == null ? 0 : reason.trim().length();
        if (n < MIN_REASON) return "Use at least " + MIN_REASON + " characters.";
        if (n > MAX_REASON) return "Keep it to " + MAX_REASON + " characters.";
        return null;
    }

    /** A signed-off file takes no new version and cannot be deleted until it is reopened. */
    public static boolean locked(String status) {
        return SIGNED_OFF.equals(status);
    }

    /** The audit note for a status change. */
    public static String note(String from, String to, String reason, boolean exception) {
        StringBuilder sb = new StringBuilder(from).append(" -> ").append(to);
        if (exception) sb.append(" [same person, no one else available]");
        if (reason != null && !reason.isBlank()) sb.append(": ").append(reason.trim());
        return sb.length() > 500 ? sb.substring(0, 500) : sb.toString();
    }

    private static Decision invalid(String from, String past) {
        return Decision.no(INVALID_TRANSITION, "Cannot mark " + past + ", the file is currently " + from);
    }
}
