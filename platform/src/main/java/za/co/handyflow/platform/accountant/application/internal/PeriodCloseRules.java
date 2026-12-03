package za.co.handyflow.platform.accountant.application.internal;

import java.time.LocalDate;

/** Closing and reopening a client's accounting month. Pure, so it is tested without Spring. */
public final class PeriodCloseRules {
    private PeriodCloseRules() {}

    public static final int MIN_REASON = 10;
    public static final int MAX_REASON = 500;

    /** Null when the month may be closed, otherwise why not. {@code status} is null for a month nobody has used yet. */
    public static String closeProblem(int year, int month, String status, long unpostedJournals, LocalDate today) {
        if (month < 1 || month > 12) return "Choose a month from 1 to 12";
        if ("LOCKED".equals(status)) return "This month is already closed";
        LocalDate lastDay = LocalDate.of(year, month, 1).plusMonths(1).minusDays(1);
        if (!lastDay.isBefore(today)) return "A month can only be closed after its last day (" + lastDay + ")";
        if (unpostedJournals > 0)
            return unpostedJournals + (unpostedJournals == 1 ? " journal in this month is" : " journals in this month are")
                    + " not posted yet. Post or reverse them first";
        return null;
    }

    /** Null when the month may be reopened, otherwise why not. */
    public static String reopenProblem(String status, String reason) {
        if (!"LOCKED".equals(status)) return "This month is not closed";
        if (reason == null || reason.trim().length() < MIN_REASON)
            return "Say why the month is being reopened (at least " + MIN_REASON + " characters)";
        if (reason.trim().length() > MAX_REASON) return "Keep the reason to " + MAX_REASON + " characters";
        return null;
    }
}
