package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;

/** What counts as a valid interview booking, and what can still be done to one. Pure rules, no database. */
public final class RecAgencyInterviewRules {
    private RecAgencyInterviewRules() {}

    public static final Set<String> KINDS = Set.of("PHONE", "VIDEO", "IN_PERSON");
    public static final Set<String> CHANNELS = Set.of("PHONE", "EMAIL", "WHATSAPP", "SMS", "IN_PERSON", "OTHER");
    public static final Set<String> DIRECTIONS = Set.of("SENT", "RECEIVED");
    public static final int DEFAULT_MINUTES = 60;
    public static final int MIN_MINUTES = 15;
    public static final int MAX_MINUTES = 480;
    public static final int MAX_ROUND = 10;

    public static String upper(String s) {
        return s == null ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    public static String checkKind(String kind) {
        String k = upper(kind);
        if (k == null || !KINDS.contains(k)) throw new IllegalArgumentException("Interview type must be phone, video or in person");
        return k;
    }

    public static int checkMinutes(Integer minutes) {
        int m = minutes == null ? DEFAULT_MINUTES : minutes;
        if (m < MIN_MINUTES || m > MAX_MINUTES) throw new IllegalArgumentException("An interview lasts between " + MIN_MINUTES + " minutes and " + MAX_MINUTES / 60 + " hours");
        return m;
    }

    public static int checkRound(Integer round) {
        int r = round == null ? 1 : round;
        if (r < 1 || r > MAX_ROUND) throw new IllegalArgumentException("Interview round must be between 1 and " + MAX_ROUND);
        return r;
    }

    /** A booking is made for a time still to come. A small grace lets someone log an interview that has just started. */
    public static void checkInFuture(Instant at, Instant now) {
        if (at == null) throw new IllegalArgumentException("Say when the interview is");
        if (at.isBefore(now.minus(Duration.ofMinutes(15)))) throw new IllegalArgumentException("That time has already passed");
    }

    /** Only a booked interview can be moved, cancelled or closed off. */
    public static void checkStillBooked(String status) {
        if (!"SCHEDULED".equals(status)) throw new IllegalStateException("This interview is already " + status.toLowerCase(Locale.ROOT).replace('_', ' '));
    }

    public static String checkChannel(String channel) {
        String c = upper(channel);
        if (c == null || !CHANNELS.contains(c)) throw new IllegalArgumentException("Pick how you got in touch: phone, email, WhatsApp, SMS, in person or other");
        return c;
    }

    public static String checkDirection(String direction) {
        String d = upper(direction);
        if (d == null || !DIRECTIONS.contains(d)) throw new IllegalArgumentException("Say whether it was sent or received");
        return d;
    }
}
