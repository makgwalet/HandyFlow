package za.co.handyflow.platform.projects.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * An overdue milestone is mentioned on the day after it was due, then after a week, two weeks and a month, and then left alone.
 * The daily job used to email every admin about every overdue milestone, every day, for ever.
 */
public final class OverdueNoticeRules {
    private OverdueNoticeRules() {}

    public static long daysOverdue(LocalDate plannedEnd, LocalDate today) {
        return ChronoUnit.DAYS.between(plannedEnd, today);
    }

    public static boolean shouldNotify(long daysOverdue) {
        return daysOverdue == 1 || daysOverdue == 7 || daysOverdue == 14 || daysOverdue == 30;
    }
}
