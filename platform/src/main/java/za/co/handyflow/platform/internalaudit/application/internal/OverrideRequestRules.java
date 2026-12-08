package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.List;
import java.util.UUID;

/**
 * Rules for asking to change an area's risk level after its annual plan is approved (V1128). Pure logic, no database.
 * <ul>
 *   <li>The requested level must be one of LOW, MEDIUM, HIGH, CRITICAL and must differ from the current final risk.</li>
 *   <li>The reason is 10 to 500 characters.</li>
 *   <li>The person who asked cannot approve their own request, unless they record a reason of 10 to 500 characters (a one-person team has
 *       no one else). The exception is written to the audit trail.</li>
 *   <li>Rejecting needs a note, so the requester knows why.</li>
 * </ul>
 */
public final class OverrideRequestRules {
    private OverrideRequestRules() {}

    public static final int MIN_REASON = 10, MAX_REASON = 500, MIN_NOTE = 10, MAX_NOTE = 500;
    public static final String INVALID_CODE = "INVALID_OVERRIDE", SEPARATION_CODE = "SEGREGATION_OF_DUTIES";
    public static final List<String> LEVELS = List.of("LOW", "MEDIUM", "HIGH", "CRITICAL");

    public static String requestProblem(String currentFinalRisk, String requestedRisk, String reason) {
        if (requestedRisk == null || !LEVELS.contains(requestedRisk)) return "Choose LOW, MEDIUM, HIGH or CRITICAL.";
        if (requestedRisk.equals(currentFinalRisk)) return "The area is already rated " + currentFinalRisk + ".";
        String clean = reason == null ? "" : reason.trim();
        if (clean.length() < MIN_REASON || clean.length() > MAX_REASON) return "The reason must be " + MIN_REASON + " to " + MAX_REASON + " characters.";
        return null;
    }

    /** allowed: may go ahead. waived: only because of a recorded exception. message and code: why not. */
    public record Decision(boolean allowed, boolean waived, String message, String code) {
        static Decision ok() { return new Decision(true, false, null, null); }
        static Decision waivedOk() { return new Decision(true, true, null, null); }
        static Decision refused(String m, String c) { return new Decision(false, false, m, c); }
    }

    public static Decision approval(UUID requestedBy, UUID approver, String note) {
        if (requestedBy == null || approver == null || !approver.equals(requestedBy)) return Decision.ok();
        String clean = note == null ? "" : note.trim();
        if (clean.length() < MIN_NOTE || clean.length() > MAX_NOTE)
            return Decision.refused("You asked for this change, so someone else must approve it. A one-person team can approve it by giving a reason of "
                    + MIN_NOTE + " to " + MAX_NOTE + " characters.", SEPARATION_CODE);
        return Decision.waivedOk();
    }

    public static String rejectProblem(String note) {
        String clean = note == null ? "" : note.trim();
        return clean.length() < MIN_NOTE || clean.length() > MAX_NOTE ? "Say why the change is rejected (" + MIN_NOTE + " to " + MAX_NOTE + " characters)." : null;
    }
}
