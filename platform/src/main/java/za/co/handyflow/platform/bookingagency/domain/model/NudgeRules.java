package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * When a client is nudged about a booking still waiting for their approval. Pure.
 * First nudge 24 hours after the request, the second 24 hours after the first, never more than {@link #MAX_NUDGES}, never once the booking time
 * is less than 2 hours away or has passed (a nudge then is too late to be useful; the booking can still be declined to clear it).
 */
public final class NudgeRules {

    private NudgeRules() {}

    public static final int MAX_NUDGES = 2;
    public static final int WAIT_HOURS = 24;
    public static final int MIN_LEAD_HOURS = 2;

    public static boolean due(String status, int nudgesSent, Instant createdAt, Instant lastNudgeAt, LocalDateTime start, String clientZone, Instant now) {
        if (!ApprovalRules.PENDING.equals(status)) return false;
        if (nudgesSent >= MAX_NUDGES || createdAt == null || now == null || start == null) return false;
        Instant since = lastNudgeAt != null ? lastNudgeAt : createdAt;
        if (Duration.between(since, now).toHours() < WAIT_HOURS) return false;
        ZoneId zone = ReminderRules.zone(clientZone);
        LocalDateTime nowLocal = LocalDateTime.ofInstant(now, zone);
        return start.isAfter(nowLocal.plusHours(MIN_LEAD_HOURS));
    }
}
