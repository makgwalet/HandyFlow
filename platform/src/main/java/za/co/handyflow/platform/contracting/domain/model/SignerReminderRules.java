package za.co.handyflow.platform.contracting.domain.model;

import java.time.Duration;
import java.time.Instant;

/**
 * When a signer who has not signed is reminded: three days after their link first went out, then every three days, at most three
 * times. A signer whose link has not gone out yet (it is not their turn) is never reminded.
 */
public final class SignerReminderRules {
    private SignerReminderRules() {}

    public static final Duration GAP = Duration.ofDays(3);
    public static final int MAX_REMINDERS = 3;

    public static boolean due(Instant linkSentAt, Instant lastRemindedAt, int remindersSent, Instant now) {
        if (remindersSent >= MAX_REMINDERS || linkSentAt == null || now == null) return false;
        Instant reference = lastRemindedAt != null && lastRemindedAt.isAfter(linkSentAt) ? lastRemindedAt : linkSentAt;
        return !reference.plus(GAP).isAfter(now);
    }
}
