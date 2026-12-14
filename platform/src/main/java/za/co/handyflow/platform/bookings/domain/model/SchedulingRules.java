package za.co.handyflow.platform.bookings.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The one set of rules for "can this appointment go here?", used by the free-times list, by creating a booking and by moving one.
 * Pure: no database, no clock. All times are whole minutes since midnight, so nothing can wrap past midnight or loop forever.
 *
 * A booking takes its own time [start, start + duration]. It also needs its before/after buffers kept clear: two bookings clash when their
 * buffered spans overlap. A booking may not run past midnight.
 */
public final class SchedulingRules {

    private SchedulingRules() {}

    public static final int DAY = 1440;
    /** Longest booking the module accepts. */
    public static final int MAX_DURATION_MINUTES = 720;

    /** A stretch of the day, in minutes since midnight. {@code end} may be 1440 (midnight at the end of the day). */
    public record Span(int start, int end) {
        public boolean overlaps(Span o) { return start < o.end && end > o.start; }
    }

    public static final Span FULL_DAY = new Span(0, DAY);

    // ── Reading times ────────────────────────────────────────────────────────

    public static int minutes(LocalTime t) { return t.getHour() * 60 + t.getMinute(); }

    /** The end of a working span or block: 00:00 as an END (with a later start) means the end of the day, 24:00. */
    public static int endMinutes(LocalTime start, LocalTime end) {
        int e = minutes(end);
        return (e == 0 && minutes(start) > 0) ? DAY : e;
    }

    public static LocalTime timeOf(int minutes) {
        return minutes >= DAY ? LocalTime.MIDNIGHT : LocalTime.of(minutes / 60, minutes % 60);
    }

    /** 0 = Sunday … 6 = Saturday, as stored in booking_availability. */
    public static int dayOfWeek(LocalDate d) { return d.getDayOfWeek().getValue() % 7; }

    // ── Checking what staff type in ──────────────────────────────────────────

    /** Working hours: null when fine, else a code. */
    public static String hoursProblem(int dayOfWeek, LocalTime start, LocalTime end) {
        if (dayOfWeek < 0 || dayOfWeek > 6) return "BAD_DAY";
        if (start == null || end == null) return "HOURS_MISSING";
        if (endMinutes(start, end) <= minutes(start)) return "HOURS_ORDER";
        return null;
    }

    /** A block is a whole day (no times) or a stretch with both times. */
    public static String blockProblem(LocalTime start, LocalTime end) {
        if (start == null && end == null) return null;
        if (start == null || end == null) return "BLOCK_PARTIAL";
        if (endMinutes(start, end) <= minutes(start)) return "BLOCK_ORDER";
        return null;
    }

    // ── The booking itself ───────────────────────────────────────────────────

    /** The time a booking keeps clear, buffers included. */
    public static Span occupied(int start, int duration, int bufferBefore, int bufferAfter) {
        return new Span(start - Math.max(0, bufferBefore), start + duration + Math.max(0, bufferAfter));
    }

    /**
     * Why an appointment cannot go here, or null if it can.
     *
     * @param shifts   the working spans of that day for that person (empty = not working)
     * @param blocks   blocked spans on that day (a whole-day block is {@link #FULL_DAY})
     * @param busy     the buffered spans of the other active bookings of that person on that day
     * @param now      the time now on the business's own clock
     */
    public static String problem(LocalDate date, int start, int duration, int bufferBefore, int bufferAfter,
                                 List<Span> shifts, List<Span> blocks, List<Span> busy,
                                 LocalDateTime now, int leadMinutes, int maxAdvanceDays) {
        if (duration <= 0 || duration > MAX_DURATION_MINUTES) return "BAD_DURATION";
        if (start < 0 || start + duration > DAY) return "CROSSES_MIDNIGHT";
        LocalDateTime at = date.atStartOfDay().plusMinutes(start);
        if (at.isBefore(now)) return "PAST";
        if (leadMinutes > 0 && at.isBefore(now.plusMinutes(leadMinutes))) return "TOO_SOON";
        if (maxAdvanceDays > 0 && date.isAfter(now.toLocalDate().plusDays(maxAdvanceDays))) return "TOO_FAR";
        Span own = new Span(start, start + duration);
        boolean inside = shifts.stream().anyMatch(s -> own.start() >= s.start() && own.end() <= s.end());
        if (!inside) return "OUTSIDE_HOURS";
        if (blocks.stream().anyMatch(own::overlaps)) return "BLOCKED";
        Span keep = occupied(start, duration, bufferBefore, bufferAfter);
        if (busy.stream().anyMatch(keep::overlaps)) return "TAKEN";
        return null;
    }

    /** Every start (in minutes) that can be booked, on a grid of {@code step} minutes from each shift's start. Always ends: it is a bounded counting loop. */
    public static List<Integer> freeStarts(LocalDate date, int duration, int bufferBefore, int bufferAfter,
                                           List<Span> shifts, List<Span> blocks, List<Span> busy,
                                           LocalDateTime now, int leadMinutes, int maxAdvanceDays, int step) {
        List<Integer> out = new ArrayList<>();
        int s = Math.max(1, step);
        for (Span shift : shifts) {
            for (int t = shift.start(); t + duration <= Math.min(shift.end(), DAY) && t < DAY; t += s) {
                if (problem(date, t, duration, bufferBefore, bufferAfter, shifts, blocks, busy, now, leadMinutes, maxAdvanceDays) == null && !out.contains(t)) out.add(t);
            }
        }
        out.sort(Integer::compare);
        return out;
    }

    /** The working spans of the day: the person's own rows replace the business rows for that weekday. */
    public static List<Span> shiftsFor(List<Span> staffRowsForDay, List<Span> businessRowsForDay) {
        return staffRowsForDay != null && !staffRowsForDay.isEmpty() ? staffRowsForDay : (businessRowsForDay == null ? List.of() : businessRowsForDay);
    }

    public static String message(String code) {
        return switch (code) {
            case "BAD_DURATION" -> "The length of this service is not valid.";
            case "CROSSES_MIDNIGHT" -> "A booking cannot run past midnight.";
            case "PAST" -> "That time has already passed.";
            case "TOO_SOON" -> "That time is too soon for this service. Please choose a later time.";
            case "TOO_FAR" -> "That date is too far ahead for this service.";
            case "OUTSIDE_HOURS" -> "That time is outside working hours.";
            case "BLOCKED" -> "That time is blocked (leave, holiday or break).";
            case "TAKEN" -> "This time slot is no longer available. Please choose another slot.";
            case "BAD_DAY" -> "The day of the week must be from 0 (Sunday) to 6 (Saturday).";
            case "HOURS_MISSING" -> "Give both a start and an end time.";
            case "HOURS_ORDER" -> "The end time must be after the start time.";
            case "BLOCK_PARTIAL" -> "Give both a start and an end time, or leave both empty to block the whole day.";
            case "BLOCK_ORDER" -> "The end of the block must be after its start.";
            default -> "That is not possible.";
        };
    }
}
