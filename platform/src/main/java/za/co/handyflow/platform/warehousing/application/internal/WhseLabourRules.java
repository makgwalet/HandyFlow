package za.co.handyflow.platform.warehousing.application.internal;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Warehouse labour time: task types, corrections and the split of a timer across days. Pure, no database. */
public final class WhseLabourRules {
    private WhseLabourRules() {}

    public static final List<String> TASK_TYPES = List.of("RECEIVE", "PUTAWAY", "PICK", "PACK", "COUNT", "LOAD", "OTHER");
    public static final int REASON_MIN = 5, REASON_MAX = 500, MAX_CORRECTION_MINUTES = 1440, MAX_REPORT_DAYS = 92;

    public static String checkTaskType(String t) {
        String v = t == null ? "" : t.strip().toUpperCase(java.util.Locale.ROOT);
        if (!TASK_TYPES.contains(v)) throw new IllegalArgumentException("Task type must be one of: " + String.join(", ", TASK_TYPES) + ".");
        return v;
    }

    /** What a worker is called in a list: first and last name, or a plain placeholder. Never the email address. */
    public static String workerName(String first, String last) {
        String v = ((first == null ? "" : first.strip()) + " " + (last == null ? "" : last.strip())).strip();
        return v.isEmpty() ? "Unnamed user" : v;
    }

    public static String checkReason(String r) {
        String v = r == null ? "" : r.strip();
        if (v.length() < REASON_MIN) throw new IllegalArgumentException("Say why, in at least " + REASON_MIN + " characters.");
        if (v.length() > REASON_MAX) throw new IllegalArgumentException("The reason can be at most " + REASON_MAX + " characters.");
        return v;
    }

    public static void checkCorrectionMinutes(Integer m) {
        if (m == null || m == 0) throw new IllegalArgumentException("The correction cannot be zero minutes.");
        if (Math.abs(m) > MAX_CORRECTION_MINUTES) throw new IllegalArgumentException("A correction can be at most " + MAX_CORRECTION_MINUTES + " minutes (one day) either way.");
    }

    /** A correction is for a day that has started, not a future one. */
    public static void checkCorrectionDate(LocalDate date, LocalDate today) {
        if (date == null) throw new IllegalArgumentException("Give the date the work was done.");
        if (date.isAfter(today)) throw new IllegalArgumentException("A correction cannot be for a future day.");
    }

    /** Only the worker, or a manager, may stop a timer. */
    public static void checkCanStop(java.util.UUID owner, java.util.UUID actor, boolean manager) {
        if (!manager && !owner.equals(actor)) throw new org.springframework.security.access.AccessDeniedException("You can only stop your own timer.");
    }

    public static void checkRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) throw new IllegalArgumentException("Give a from and a to date.");
        if (to.isBefore(from)) throw new IllegalArgumentException("The to date is before the from date.");
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1 > MAX_REPORT_DAYS) throw new IllegalArgumentException("A report can cover at most " + MAX_REPORT_DAYS + " days.");
    }

    /** Whole minutes between two instants, rounded down. Never negative. */
    public static long minutes(Instant start, Instant end) {
        if (end.isBefore(start)) return 0;
        return Duration.between(start, end).toMinutes();
    }

    /** Splits a timer across the calendar days (in the given zone) it covers, in whole seconds, then rounds each day down to minutes. */
    public static Map<LocalDate, Long> secondsPerDay(Instant start, Instant end, ZoneId zone) {
        Map<LocalDate, Long> out = new TreeMap<>();
        Instant cur = start;
        while (cur.isBefore(end)) {
            LocalDate day = cur.atZone(zone).toLocalDate();
            Instant dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant();
            Instant stop = dayEnd.isBefore(end) ? dayEnd : end;
            out.put(day, Duration.between(cur, stop).getSeconds());
            cur = stop;
        }
        return out;
    }

    public static ZoneId zone(String id) {
        try { return ZoneId.of(id == null || id.isBlank() ? "Africa/Johannesburg" : id.strip()); }
        catch (RuntimeException e) { throw new IllegalArgumentException("That time zone is not known."); }
    }
}
