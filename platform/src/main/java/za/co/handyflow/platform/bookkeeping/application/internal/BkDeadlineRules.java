package za.co.handyflow.platform.bookkeeping.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Pure rules for when a month's books are due (Bookkeeping work queue). Calendar days; weekends and holidays are not skipped. */
public final class BkDeadlineRules {

    private BkDeadlineRules() {}

    public static final int DEFAULT_DUE_DAY = 10;

    public static String dueDayProblem(Integer day) {
        return day == null || day < 1 || day > 28 ? "The due day must be between 1 and 28." : null;
    }

    /** The books for a month are due on this day of the following month. */
    public static LocalDate dueDate(LocalDate monthStart, int dueDay) {
        return monthStart.withDayOfMonth(1).plusMonths(1).withDayOfMonth(dueDay);
    }

    /** Whole days past the due date; zero when not yet due or when there is no open month. */
    public static long overdueDays(LocalDate oldestOpenMonth, int dueDay, LocalDate today) {
        if (oldestOpenMonth == null) return 0;
        long d = ChronoUnit.DAYS.between(dueDate(oldestOpenMonth, dueDay), today);
        return Math.max(d, 0);
    }
}
