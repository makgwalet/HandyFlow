package za.co.handyflow.platform.internalaudit.application.internal;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Rules for formally accepting a register risk (V1132). Pure logic, no database.
 * <ul>
 *   <li>Only an OPEN risk can be accepted. The reason is 20 to 500 characters. The acceptance runs until a date after today and at most a year ahead.</li>
 *   <li>The approver cannot be the person who asked, or the risk's owner, unless they record a reason of 10 to 500 characters (a one-person team has
 *       no one else). The exception is written to the audit trail.</li>
 *   <li>When the date has passed the acceptance has expired: the risk goes back to OPEN so it is looked at again.</li>
 * </ul>
 */
public final class RiskAcceptanceRules {
    private RiskAcceptanceRules() {}

    public static final int MIN_REASON = 20, MAX_REASON = 500, MIN_NOTE = 10, MAX_NOTE = 500, MAX_DAYS_AHEAD = 365;
    public static final String INVALID_CODE = "INVALID_ACCEPTANCE", SEPARATION_CODE = "SEGREGATION_OF_DUTIES", REQUIRED_CODE = "ACCEPTANCE_REQUIRED";
    /** Days before the end date on which the risk owner is reminded. */
    public static final int[] REMIND_DAYS_BEFORE = {30, 7, 1};

    public static String requestProblem(String riskStatus, String reason, LocalDate until, LocalDate today) {
        if (!"OPEN".equals(riskStatus)) return "Only an open risk can be accepted.";
        String clean = reason == null ? "" : reason.trim();
        if (clean.length() < MIN_REASON || clean.length() > MAX_REASON) return "The reason must be " + MIN_REASON + " to " + MAX_REASON + " characters.";
        if (until == null) return "Say the date the acceptance runs until.";
        if (!until.isAfter(today)) return "The acceptance must run until a date after today.";
        if (until.isAfter(today.plusDays(MAX_DAYS_AHEAD))) return "An acceptance can run for at most a year. Choose a date within " + MAX_DAYS_AHEAD + " days.";
        return null;
    }

    public static boolean conflicted(UUID requestedBy, UUID riskOwner, UUID approver) {
        return approver != null && (approver.equals(requestedBy) || approver.equals(riskOwner));
    }

    public static OverrideRequestRules.Decision approval(UUID requestedBy, UUID riskOwner, UUID approver, String note) {
        if (!conflicted(requestedBy, riskOwner, approver)) return OverrideRequestRules.Decision.ok();
        String clean = note == null ? "" : note.trim();
        if (clean.length() < MIN_NOTE || clean.length() > MAX_NOTE)
            return OverrideRequestRules.Decision.refused((approver.equals(riskOwner) ? "You own this risk" : "You asked for this acceptance")
                    + ", so someone else must accept it. A one-person team can do it by giving a reason of " + MIN_NOTE + " to " + MAX_NOTE + " characters.", SEPARATION_CODE);
        return OverrideRequestRules.Decision.waivedOk();
    }

    public static String rejectProblem(String note) { return OverrideRequestRules.rejectProblem(note); }

    /** True when the acceptance ran until a date before today. An acceptance with no recorded date (made before V1132) never expires. */
    public static boolean expired(LocalDate until, LocalDate today) { return until != null && until.isBefore(today); }

    public static boolean reminderDue(LocalDate until, LocalDate today) {
        if (until == null) return false;
        long left = java.time.temporal.ChronoUnit.DAYS.between(today, until);
        for (int d : REMIND_DAYS_BEFORE) if (left == d) return true;
        return false;
    }
}
