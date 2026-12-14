package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The rules of the diary, with no database. Times are the client's own wall-clock time (what the agent sees and types, in the client's time zone).
 * <ul>
 *   <li>A resource works on the days it has opening hours for; a day with no hours, or a closure, is closed.</li>
 *   <li>A booking must start and end inside one day's hours and must not run into the break.</li>
 *   <li>A booking blocks the resource for its length plus the buffer after it. The buffer is kept apart from the booking's end,
 *       so the customer still sees the real length.</li>
 * </ul>
 */
public final class SchedulingRules {
    private SchedulingRules() {}

    /** One working day of a resource. {@code breakStart}/{@code breakEnd} are null when there is no break. */
    public record Day(LocalTime open, LocalTime close, LocalTime breakStart, LocalTime breakEnd) {}

    /** A stretch of time that is taken, buffer included. */
    public record Span(LocalDateTime from, LocalDateTime to) {}

    /** How far in the past a booking may start (a call that runs a little over, or a clock a few minutes off). */
    public static final Duration PAST_GRACE = Duration.ofMinutes(5);

    public static final String IN_THE_PAST = "IN_THE_PAST";
    public static final String CLOSED = "CLOSED";
    public static final String NOT_WORKING_DAY = "NOT_WORKING_DAY";
    public static final String OUTSIDE_HOURS = "OUTSIDE_HOURS";
    public static final String DURING_BREAK = "DURING_BREAK";

    /**
     * Why this booking cannot be made, or null when it fits. {@code day} is null when the resource does not work that day;
     * {@code closure} is the reason text of a closure that covers the date (empty text is fine), or null when there is none.
     */
    public static String problem(Day day, String closure, LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        if (start.isBefore(now.minus(PAST_GRACE))) return IN_THE_PAST;
        if (closure != null) return CLOSED;
        if (day == null) return NOT_WORKING_DAY;
        if (!start.toLocalDate().equals(end.toLocalDate())) return OUTSIDE_HOURS;
        LocalTime s = start.toLocalTime(), e = end.toLocalTime();
        if (s.isBefore(day.open()) || e.isAfter(day.close())) return OUTSIDE_HOURS;
        if (day.breakStart() != null && day.breakEnd() != null && s.isBefore(day.breakEnd()) && day.breakStart().isBefore(e)) return DURING_BREAK;
        return null;
    }

    /** The time a booking blocks until: its end plus the buffer. */
    public static LocalDateTime blockedUntil(LocalDateTime end, int bufferMinutes) {
        return end.plusMinutes(Math.max(0, bufferMinutes));
    }

    /** Two stretches clash when they share any time (touching ends do not clash). */
    public static boolean clash(LocalDateTime aFrom, LocalDateTime aTo, LocalDateTime bFrom, LocalDateTime bTo) {
        return aFrom.isBefore(bTo) && bFrom.isBefore(aTo);
    }

    /**
     * Free start times on one date, every {@code stepMinutes}. {@code day} null or a closure gives none. {@code busy} are the stretches
     * already taken (buffers included).
     */
    public static List<LocalTime> freeStarts(Day day, String closure, LocalDate date, int durationMinutes, int bufferMinutes,
                                             List<Span> busy, LocalDateTime now, int stepMinutes) {
        List<LocalTime> out = new ArrayList<>();
        if (day == null || closure != null || durationMinutes <= 0 || stepMinutes <= 0) return out;
        LocalDateTime t = date.atTime(day.open());
        LocalDateTime lastStart = date.atTime(day.close()).minusMinutes(durationMinutes);
        while (!t.isAfter(lastStart)) {
            LocalDateTime end = t.plusMinutes(durationMinutes);
            LocalDateTime blocked = blockedUntil(end, bufferMinutes);
            boolean free = problem(day, null, t, end, now) == null;
            for (Span s : busy) {
                if (!free) break;
                if (clash(t, blocked, s.from(), s.to())) free = false;
            }
            if (free) out.add(t.toLocalTime());
            t = t.plusMinutes(stepMinutes);
        }
        return out;
    }

    /** Plain-English version of a problem code, for the agent. */
    public static String explain(String code, String closureReason) {
        return switch (code) {
            case IN_THE_PAST -> "That time has already passed.";
            case CLOSED -> closureReason == null || closureReason.isBlank() ? "The business is closed on that day." : "Closed on that day: " + closureReason + ".";
            case NOT_WORKING_DAY -> "This resource does not work on that day.";
            case OUTSIDE_HOURS -> "That time is outside this resource's working hours.";
            case DURING_BREAK -> "That time falls in this resource's break.";
            default -> "That time cannot be booked.";
        };
    }
}
