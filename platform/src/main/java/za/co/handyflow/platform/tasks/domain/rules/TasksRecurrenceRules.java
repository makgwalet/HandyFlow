package za.co.handyflow.platform.tasks.domain.rules;

import java.time.LocalDate;
import java.util.Set;

/** How a repeating task works out when its next copy is due. Nothing here touches the database. */
public final class TasksRecurrenceRules {

    public static final String DAY = "DAY", WEEK = "WEEK", MONTH = "MONTH";
    public static final int MAX_EVERY = 99;
    private static final Set<String> UNITS = Set.of(DAY, WEEK, MONTH);

    private TasksRecurrenceRules() {}

    /** A readable problem with the unit and count, or null. Both must be given together; neither means "does not repeat". */
    public static String problem(String unit, Integer every) {
        if (unit == null && every == null) return null;
        if (unit == null || every == null) return "Say how often the task repeats";
        if (!UNITS.contains(unit)) return "A task can repeat every day, week or month";
        if (every < 1 || every > MAX_EVERY) return "Repeat every 1 to " + MAX_EVERY + " " + unit.toLowerCase() + "s";
        return null;
    }

    /**
     * The due date of the next copy: the first date in the series, counted from this task's due date, that is after today. So finishing a
     * weekly task three weeks late gives a copy due next week, not three copies already overdue. A month end stays at the month end
     * (31 January plus a month is 28 February). Null when the task has no due date or does not repeat.
     */
    public static LocalDate nextDue(LocalDate due, String unit, Integer every, LocalDate today) {
        if (due == null || unit == null || every == null || problem(unit, every) != null) return null;
        LocalDate next = due;
        for (int i = 0; i < 20000; i++) {
            next = step(due, unit, every, i + 1);
            if (next.isAfter(today)) return next;
        }
        return null;
    }

    /** n steps from the start, always counted from the start so a clamped month end does not drift (31 Jan, 28 Feb, 31 Mar). */
    private static LocalDate step(LocalDate start, String unit, int every, int n) {
        long k = (long) every * n;
        return switch (unit) {
            case DAY -> start.plusDays(k);
            case WEEK -> start.plusWeeks(k);
            default -> start.plusMonths(k);
        };
    }

    public static String label(String unit, Integer every) {
        if (unit == null || every == null) return "";
        String u = unit.toLowerCase();
        return every == 1 ? "every " + u : "every " + every + " " + u + "s";
    }
}
