package za.co.handyflow.platform.crm.application.internal;

import java.time.Duration;

/** The rules of the webhook outbox. Pure, no database. */
public final class CrmOutboxRules {
    private CrmOutboxRules() {}

    public static final String PENDING = "PENDING", RETRY = "RETRY", DELIVERED = "DELIVERED", DEAD = "DEAD";

    /** A message being sent is held back this long, so a second server does not pick it up too. */
    public static final Duration LEASE = Duration.ofMinutes(2);
    /** How many a worker takes at once. */
    public static final int BATCH = 20;
    /** Finished messages (delivered or given up) are kept this long. */
    public static final int KEEP_DAYS = 30;

    public enum Decision { DELIVERED, RETRY, DEAD }

    /** What happens to a message after an attempt: delivered; tried again later if the receiver was busy or down and attempts remain; otherwise given up. */
    public static Decision decide(boolean ok, int attemptNo, Integer statusCode, String detail) {
        if (ok) return Decision.DELIVERED;
        if (attemptNo >= WebhookRules.MAX_ATTEMPTS || !WebhookRules.retryable(statusCode, detail)) return Decision.DEAD;
        return Decision.RETRY;
    }

    /** The wait before the next attempt. */
    public static Duration delay(int attemptNo) { return WebhookRules.retryDelay(attemptNo); }

    /** Only a message that was given up can be sent again by hand. One still waiting will be sent anyway; a delivered one was received. */
    public static boolean canResend(String status) { return DEAD.equals(status); }

    /** What a person reads. */
    public static String label(String status) {
        return switch (status == null ? "" : status) {
            case PENDING -> "Waiting to send";
            case RETRY -> "Will try again";
            case DELIVERED -> "Delivered";
            case DEAD -> "Failed";
            default -> "Unknown";
        };
    }
}
