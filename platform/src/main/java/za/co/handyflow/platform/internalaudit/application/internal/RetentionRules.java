package za.co.handyflow.platform.internalaudit.application.internal;

import java.time.LocalDate;

/**
 * How long audit records are kept, and what a legal hold does (V1136). Pure logic, no database.
 * <ul>
 *   <li>Retention runs from the later of the engagement's end date and the date its report was issued, for the company's retention years (1 to 30, default 7).</li>
 *   <li>Only a closed engagement can be past retention. A legal hold, on that engagement or on all engagements, always wins.</li>
 *   <li>Past retention means "may be considered for disposal by a person". Nothing is deleted automatically.</li>
 * </ul>
 */
public final class RetentionRules {
    private RetentionRules() {}

    public static final int DEFAULT_YEARS = 7, MIN_YEARS = 1, MAX_YEARS = 30, MIN_TEXT = 10, MAX_TEXT = 500;
    public static final String HELD_CODE = "LEGAL_HOLD", INVALID_CODE = "INVALID_RETENTION";

    public static String yearsProblem(int years) {
        return years < MIN_YEARS || years > MAX_YEARS ? "Keep records for " + MIN_YEARS + " to " + MAX_YEARS + " years." : null;
    }

    public static String reasonProblem(String reason, String what) {
        String c = reason == null ? "" : reason.trim();
        return c.length() < MIN_TEXT || c.length() > MAX_TEXT ? what + " (" + MIN_TEXT + " to " + MAX_TEXT + " characters)." : null;
    }

    /** The start of the retention period, or null when the engagement has no end date and no issued report. */
    public static LocalDate startOf(LocalDate endDate, LocalDate issuedOn) {
        if (endDate == null) return issuedOn;
        if (issuedOn == null) return endDate;
        return issuedOn.isAfter(endDate) ? issuedOn : endDate;
    }

    public static LocalDate retainUntil(LocalDate endDate, LocalDate issuedOn, int years) {
        LocalDate s = startOf(endDate, issuedOn);
        return s == null ? null : s.plusYears(years);
    }

    public enum State { HELD, WITHIN_RETENTION, PAST_RETENTION, NOT_CLOSED, NO_DATE }

    public static State state(String engagementStatus, boolean held, LocalDate retainUntil, LocalDate today) {
        if (held) return State.HELD;
        if (!"CLOSED".equals(engagementStatus)) return State.NOT_CLOSED;
        if (retainUntil == null) return State.NO_DATE;
        return today.isAfter(retainUntil) ? State.PAST_RETENTION : State.WITHIN_RETENTION;
    }

    public static String heldMessage(String reason) {
        return "This engagement is under legal hold, so its workpapers cannot be deleted." + (reason == null || reason.isBlank() ? "" : " Reason: " + reason.trim());
    }
}
