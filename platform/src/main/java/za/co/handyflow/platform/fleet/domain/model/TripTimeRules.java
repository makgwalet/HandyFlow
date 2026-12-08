package za.co.handyflow.platform.fleet.domain.model;

import java.time.Duration;
import java.time.Instant;

/** When a trip may end. Pure so it is easy to test. */
public final class TripTimeRules {
    private TripTimeRules() {}

    /** A clock a little ahead of the server's is fine; more than this is a typo. */
    static final Duration CLOCK_SLACK = Duration.ofMinutes(5);

    /**
     * The time to store as the trip's end. No time given means now. An end before the start, or well in the future, is refused:
     * a trip with no end time would also stay "active" for ever, because active means no end time.
     */
    public static Instant resolveEnd(Instant startAt, Instant endAt, Instant now) {
        Instant end = endAt != null ? endAt : now;
        if (startAt != null && end.isBefore(startAt)) {
            throw new IllegalArgumentException("The trip cannot end before it started");
        }
        if (end.isAfter(now.plus(CLOCK_SLACK))) {
            throw new IllegalArgumentException("The trip end time cannot be in the future");
        }
        return end;
    }
}
