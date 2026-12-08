package za.co.handyflow.platform.earthmoving.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;

/**
 * When a hire really started and ended, and when a repaired machine carries on an earlier hire. Pure rules: no database, no clock.
 * A machine is often delivered on the 1st and captured on the 5th, or collected on a Friday and captured on Monday, so the
 * on-hire and off-hire day may be given (within limits) instead of being the moment someone clicked.
 */
public final class HireTimeRules {
    private HireTimeRules() {}

    public static final int MAX_BACKDATE_DAYS = 14;
    /** A hire that ended in a breakdown or a service stop carries on, with its contract and auto-billing, if the same customer has the machine back within this many days. */
    public static final int CONTINUATION_DAYS = 30;
    private static final LocalTime ON_HIRE_TIME = LocalTime.of(8, 0), OFF_HIRE_TIME = LocalTime.of(17, 0);

    /** The moment to record for an on-hire (or off-hire) day. Today means now; a past day means a fixed time that day. */
    public static Instant effective(LocalDate day, boolean onHire, LocalDate today, Instant now, ZoneId zone) {
        if (day == null || day.equals(today)) return now;
        Instant at = day.atTime(onHire ? ON_HIRE_TIME : OFF_HIRE_TIME).atZone(zone).toInstant();
        return at.isAfter(now) ? now : at;
    }

    /** Null when the day is acceptable, else what to tell the person. {@code floor} is the earliest day allowed (the day before is refused). */
    public static String problem(LocalDate day, LocalDate today, LocalDate floor, String what) {
        if (day == null) return null;
        if (day.isAfter(today)) return "The " + what + " date cannot be in the future.";
        if (day.isBefore(today.minusDays(MAX_BACKDATE_DAYS)))
            return "The " + what + " date can be at most " + MAX_BACKDATE_DAYS + " days back. For anything older, ask an administrator to correct it.";
        if (floor != null && day.isBefore(floor)) return "The " + what + " date cannot be before " + floor + ".";
        return null;
    }

    /** Whether a new hire of a machine carries on the hire that ended in a breakdown or service stop. */
    public static boolean continues(String previousEndReason, Instant previousReturnedAt, UUID previousCustomer, UUID newCustomer, Instant now) {
        if (previousReturnedAt == null || previousCustomer == null || !previousCustomer.equals(newCustomer)) return false;
        if (!"BREAKDOWN".equals(previousEndReason) && !"MAINTENANCE".equals(previousEndReason)) return false;
        return !previousReturnedAt.isBefore(now.minus(java.time.Duration.ofDays(CONTINUATION_DAYS)));
    }
}
