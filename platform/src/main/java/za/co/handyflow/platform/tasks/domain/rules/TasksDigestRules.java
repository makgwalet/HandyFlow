package za.co.handyflow.platform.tasks.domain.rules;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** The daily message that lists one person's overdue and soon-due tasks. */
public final class TasksDigestRules {

    /** Tasks due within this many days from today are listed as coming up. */
    public static final int LOOK_AHEAD_DAYS = 3;
    /** Lines listed before the rest are summarised as "and N more". */
    public static final int MAX_LINES = 10;

    private TasksDigestRules() {}

    public record Item(UUID taskId, UUID boardId, String title, LocalDate dueDate) {}

    public record Digest(String title, String message, int overdue, int dueToday, int comingUp) {}

    /** Null when nothing is overdue or due soon: nobody gets an empty digest. Items with no due date, or due later, are ignored. */
    public static Digest build(List<Item> items, LocalDate today) {
        if (items == null) return null;
        LocalDate last = today.plusDays(LOOK_AHEAD_DAYS);
        List<Item> relevant = new ArrayList<>();
        for (Item i : items) {
            if (i != null && i.dueDate() != null && !i.dueDate().isAfter(last)) relevant.add(i);
        }
        if (relevant.isEmpty()) return null;
        relevant.sort(Comparator.comparing(Item::dueDate).thenComparing(i -> i.title() == null ? "" : i.title()));

        int overdue = 0, dueToday = 0, comingUp = 0;
        for (Item i : relevant) {
            if (i.dueDate().isBefore(today)) overdue++;
            else if (i.dueDate().isEqual(today)) dueToday++;
            else comingUp++;
        }
        List<String> parts = new ArrayList<>();
        if (overdue > 0) parts.add(overdue + " overdue");
        if (dueToday > 0) parts.add(dueToday + " due today");
        if (comingUp > 0) parts.add(comingUp + " coming up");

        StringBuilder sb = new StringBuilder();
        int shown = Math.min(MAX_LINES, relevant.size());
        for (int n = 0; n < shown; n++) {
            Item i = relevant.get(n);
            sb.append("• ").append(i.title()).append(" — ").append(label(i.dueDate(), today)).append('\n');
        }
        if (relevant.size() > shown) sb.append("and ").append(relevant.size() - shown).append(" more");
        return new Digest("Your tasks: " + String.join(", ", parts), sb.toString().stripTrailing(), overdue, dueToday, comingUp);
    }

    private static String label(LocalDate due, LocalDate today) {
        long days = today.toEpochDay() - due.toEpochDay();
        if (days > 0) return days + (days == 1 ? " day overdue" : " days overdue");
        if (days == 0) return "due today";
        long ahead = -days;
        return ahead == 1 ? "due tomorrow" : "due in " + ahead + " days";
    }
}
