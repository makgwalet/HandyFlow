package za.co.handyflow.platform.pos.application.internal;

import java.time.Duration;
import java.time.Instant;

/**
 * When a failed or stuck shift journal is tried again by the sweep. Pure. The limit and the gap come from the owner's settings;
 * nothing here chooses a number. The wait grows with each attempt: gap x attempts made so far (at least one gap).
 */
final class PosRetryRules {

    private PosRetryRules() {}

    static boolean due(String status, Instant closedAt, Instant lastAttemptAt, int attempts, int maxAttempts, int gapMinutes, Instant now) {
        if (maxAttempts <= 0 || gapMinutes <= 0 || now == null) return false;
        boolean candidate = PosPostingRules.FAILED.equals(status) || PosPostingRules.stalePending(status, closedAt, now);
        if (!candidate) return false;
        if (attempts >= maxAttempts) return false;                       // gave up: stays on the attention list for a person
        Instant last = lastAttemptAt != null ? lastAttemptAt : closedAt;
        if (last == null) return false;
        long wait = (long) gapMinutes * Math.max(1, attempts);
        return !now.isBefore(last.plus(Duration.ofMinutes(wait)));
    }
}
