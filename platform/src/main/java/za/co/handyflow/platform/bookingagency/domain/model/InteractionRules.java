package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * Logging a contact the agency handled for a client (a call, a chat, an email ...). Pure.
 * The log is the basis for billing and service levels, so what goes in has to make sense: a known channel and outcome,
 * a start time that is not in the future and not more than 31 days back, and a sensible length.
 */
public final class InteractionRules {

    private InteractionRules() {}

    public static final Set<String> CHANNELS = Set.of("CALL", "CHAT", "EMAIL", "WHATSAPP", "SMS", "OTHER");
    public static final Set<String> DIRECTIONS = Set.of("IN", "OUT");
    public static final Set<String> OUTCOMES = Set.of("BOOKED", "RESCHEDULED", "CANCELLED", "MESSAGE_TAKEN", "INFO_GIVEN", "TRANSFERRED", "SPAM", "OTHER");
    public static final int MAX_MINUTES = 600;
    public static final int MAX_NOTES = 2000;
    public static final int MAX_DAYS_BACK = 31;
    /** Clocks differ a little between a person's computer and the server. */
    public static final int FUTURE_GRACE_MINUTES = 5;

    public static String upper(String s) { return s == null ? "" : s.trim().toUpperCase(); }

    /** What is wrong with the entry, in plain words, or null when it can be logged. */
    public static String problem(String channel, String direction, String outcome, String callerName, String callerPhone,
                                 Instant startedAt, Integer durationMinutes, String notes, Instant now) {
        if (!CHANNELS.contains(upper(channel))) return "Choose how the contact came in (call, chat, email ...).";
        if (!DIRECTIONS.contains(upper(direction))) return "Say whether it was incoming or outgoing.";
        if (!OUTCOMES.contains(upper(outcome))) return "Choose what came of it.";
        if (callerName != null && callerName.trim().length() > 200) return "The caller's name is too long.";
        if (callerPhone != null && !callerPhone.isBlank()) {
            if (callerPhone.trim().length() > 50) return "The phone number is too long.";
            if (digits(callerPhone) < 7) return "That phone number looks too short.";
        }
        if (startedAt == null) return "Enter when it started.";
        if (startedAt.isAfter(now.plus(Duration.ofMinutes(FUTURE_GRACE_MINUTES)))) return "The start time is in the future.";
        if (startedAt.isBefore(now.minus(Duration.ofDays(MAX_DAYS_BACK)))) return "Contacts can only be logged up to " + MAX_DAYS_BACK + " days late.";
        if (durationMinutes != null && (durationMinutes < 0 || durationMinutes > MAX_MINUTES)) return "The length must be between 0 and " + MAX_MINUTES + " minutes.";
        if (notes != null && notes.trim().length() > MAX_NOTES) return "The notes are too long (most " + MAX_NOTES + " characters).";
        return null;
    }

    /** Whole minutes become seconds; a missing length counts as zero. */
    public static int seconds(Integer minutes) { return minutes == null ? 0 : minutes * 60; }

    private static int digits(String s) {
        int n = 0;
        for (char c : s.toCharArray()) if (Character.isDigit(c)) n++;
        return n;
    }
}
