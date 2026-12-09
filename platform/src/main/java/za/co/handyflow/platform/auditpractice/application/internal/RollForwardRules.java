package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.Set;

/** Rules for starting the next period's engagement from a finished one. Pure, so tested without Spring or a database. */
public final class RollForwardRules {

    private RollForwardRules() {}

    private static final Set<String> ROLLABLE = Set.of("COMPLETED", "ARCHIVED");

    public static String rollProblem(String status, boolean alreadyRolled) {
        if (!ROLLABLE.contains(status)) return "Only a completed or archived engagement can be rolled forward";
        if (alreadyRolled) return "This engagement has already been rolled forward";
        return null;
    }

    /** One year on. A period that ends on the last day of a month still ends on the last day of that month (29 Feb becomes 28 Feb and back). */
    public static LocalDate nextYear(LocalDate d) {
        boolean lastDay = d.getDayOfMonth() == d.lengthOfMonth();
        LocalDate next = d.plusYears(1);
        return lastDay ? next.withDayOfMonth(next.lengthOfMonth()) : next;
    }

    /** What the new engagement's period must look like against the old: it has to start after the old one ended. */
    public static String newPeriodProblem(LocalDate oldEnd, LocalDate newStart, LocalDate newEnd) {
        String p = EngagementRules.periodProblem(newStart, newEnd);
        if (p != null) return p;
        return newStart.isAfter(oldEnd) ? null : "The new period must start after the previous one ended";
    }
}
