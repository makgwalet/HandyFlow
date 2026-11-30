package za.co.handyflow.platform.invoicing.domain.model;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** How overdue reminders are scheduled and worded. Pure. */
public final class ReminderRules {
    private ReminderRules() {}

    public static final List<Integer> DEFAULT_LADDER = List.of(1, 3, 7, 14, 30);
    public static final int DEFAULT_SEND_HOUR = 8, MIN_SEND_HOUR = 6, MAX_SEND_HOUR = 16, LATEST_HOUR = 17, MAX_STEPS = 6, MAX_DAYS = 365;

    public record Settings(boolean enabled, List<Integer> ladder, int sendHour, boolean weekdaysOnly) {
        public static final Settings DEFAULT = new Settings(true, DEFAULT_LADDER, DEFAULT_SEND_HOUR, true);
        public int[] ladderArray() { return ladder.stream().mapToInt(Integer::intValue).toArray(); }
    }

    private static final String[] LABELS = {"Payment reminder", "Second reminder", "Overdue notice", "Urgent: payment required"};

    /** The wording of the reminder at this position of the ladder: the last of several is the final notice. */
    public static String label(int index, int size) {
        if (size > 1 && index >= size - 1) return "Final notice";
        return LABELS[Math.max(0, Math.min(index, LABELS.length - 1))];
    }

    public static List<Integer> parseLadder(String text) {
        List<Integer> out = new ArrayList<>();
        if (text == null) return out;
        for (String part : text.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            try { out.add(Integer.parseInt(p)); } catch (NumberFormatException e) { out.add(-1); }
        }
        return out;
    }

    public static String formatLadder(List<Integer> ladder) {
        return String.join(",", ladder.stream().map(String::valueOf).toList());
    }

    /** Null when the ladder is acceptable. */
    public static String ladderProblem(List<Integer> ladder) {
        if (ladder == null || ladder.isEmpty()) return "Add at least one reminder day.";
        if (ladder.size() > MAX_STEPS) return "Use at most " + MAX_STEPS + " reminders.";
        int previous = 0;
        for (int d : ladder) {
            if (d < 1 || d > MAX_DAYS) return "Each reminder must be between 1 and " + MAX_DAYS + " days overdue.";
            if (d <= previous) return "List the days in increasing order, each one different.";
            previous = d;
        }
        return null;
    }

    public static String settingsProblem(List<Integer> ladder, int sendHour) {
        String p = ladderProblem(ladder);
        if (p != null) return p;
        if (sendHour < MIN_SEND_HOUR || sendHour > MAX_SEND_HOUR) return "Send reminders between " + MIN_SEND_HOUR + ":00 and " + MAX_SEND_HOUR + ":00.";
        return null;
    }

    /**
     * The earliest time a reminder may go out: now, if it is inside the sending window (from the chosen hour until 17:00, on an allowed day),
     * otherwise the next time the window opens.
     */
    public static Instant notBefore(Instant now, ZoneId zone, int sendHour, boolean weekdaysOnly) {
        LocalDateTime t = now.atZone(zone).toLocalDateTime();
        LocalDate d = t.toLocalDate();
        LocalTime open = LocalTime.of(sendHour, 0);
        if (allowed(d, weekdaysOnly)) {
            if (t.toLocalTime().isBefore(open)) return d.atTime(open).atZone(zone).toInstant();
            if (t.toLocalTime().isBefore(LocalTime.of(LATEST_HOUR, 0))) return now;
        }
        d = d.plusDays(1);
        while (!allowed(d, weekdaysOnly)) d = d.plusDays(1);
        return d.atTime(open).atZone(zone).toInstant();
    }

    private static boolean allowed(LocalDate d, boolean weekdaysOnly) {
        DayOfWeek w = d.getDayOfWeek();
        return !weekdaysOnly || (w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY);
    }
}
