package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.Duration;
import java.time.Instant;

/**
 * Taking a message for a client. Pure.
 * A message needs the caller's name, a way to reach them (phone or email) and the message itself.
 * An unread message is nudged by email: URGENT every hour (up to 3 times), NORMAL after 24 hours (up to 2 times). Read or closed messages are never nudged.
 */
public final class MessageRules {

    private MessageRules() {}

    public static final String NORMAL = "NORMAL";
    public static final String URGENT = "URGENT";
    public static final String NEW = "NEW";
    public static final String READ = "READ";
    public static final String CLOSED = "CLOSED";
    public static final int MAX_BODY = 4000;
    public static final int URGENT_MAX_NUDGES = 3;
    public static final int NORMAL_MAX_NUDGES = 2;
    public static final int URGENT_WAIT_MINUTES = 60;
    public static final int NORMAL_WAIT_MINUTES = 24 * 60;

    /** Anything that is not URGENT is NORMAL. */
    public static String urgency(String raw) {
        return raw != null && URGENT.equalsIgnoreCase(raw.trim()) ? URGENT : NORMAL;
    }

    /** What is wrong with the message, in plain words, or null when it can be saved. */
    public static String problem(String callerName, String phone, String email, String body) {
        if (callerName == null || callerName.isBlank()) return "Enter the caller's name.";
        if (callerName.trim().length() > 200) return "The caller's name is too long.";
        boolean hasPhone = phone != null && !phone.isBlank();
        boolean hasEmail = email != null && !email.isBlank();
        if (!hasPhone && !hasEmail) return "Enter a phone number or an email address so the client can reply.";
        if (hasPhone && phone.trim().length() > 50) return "The phone number is too long.";
        if (hasPhone && digits(phone) < 7) return "That phone number looks too short.";
        if (hasEmail && (email.trim().length() > 255 || !email.trim().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))) return "That email address does not look right.";
        if (body == null || body.isBlank()) return "Write the message.";
        if (body.trim().length() > MAX_BODY) return "The message is too long (most " + MAX_BODY + " characters).";
        return null;
    }

    /** An unread message that is due another nudge now. */
    public static boolean nudgeDue(String status, String urgency, int nudgesSent, Instant takenAt, Instant lastNudgeAt, Instant now) {
        if (!NEW.equals(status) || takenAt == null || now == null) return false;
        boolean urgent = URGENT.equals(urgency);
        if (nudgesSent >= (urgent ? URGENT_MAX_NUDGES : NORMAL_MAX_NUDGES)) return false;
        Instant since = lastNudgeAt != null ? lastNudgeAt : takenAt;
        return Duration.between(since, now).toMinutes() >= (urgent ? URGENT_WAIT_MINUTES : NORMAL_WAIT_MINUTES);
    }

    /** A message may be closed once, from NEW or READ. */
    public static boolean canClose(String status) { return NEW.equals(status) || READ.equals(status); }

    /** Reading moves NEW to READ; a message already read or closed stays as it is. */
    public static boolean canMarkRead(String status) { return NEW.equals(status); }

    private static int digits(String s) {
        int n = 0;
        for (char c : s.toCharArray()) if (Character.isDigit(c)) n++;
        return n;
    }
}
