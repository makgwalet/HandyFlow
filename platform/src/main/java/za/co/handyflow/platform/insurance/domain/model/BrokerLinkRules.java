package za.co.handyflow.platform.insurance.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

/** Rules for a broker's private link. The secret is 256 random bits; only its SHA-256 is stored. */
public final class BrokerLinkRules {
    private BrokerLinkRules() {}

    public static final List<Integer> DAYS = List.of(7, 30, 90);
    private static final Pattern TOKEN = Pattern.compile("^[0-9a-f]{64}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public static boolean tokenFormatOk(String token) { return token != null && TOKEN.matcher(token).matches(); }

    public static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** @return first problem with a new link, or null */
    public static String problem(String label, String email, Integer days) {
        if (label == null || label.isBlank()) return "Give the link a name, for example the broker's company";
        if (label.trim().length() > 150) return "The name is too long (150 characters at most)";
        if (email != null && !email.isBlank() && (email.trim().length() > 255 || !EMAIL.matcher(email.trim()).matches())) return "That email address does not look right";
        if (days == null || !DAYS.contains(days)) return "The link can last 7, 30 or 90 days";
        return null;
    }

    /** ACTIVE, EXPIRED or REVOKED. */
    public static String state(Instant expiresAt, Instant revokedAt, Instant now) {
        if (revokedAt != null) return "REVOKED";
        if (expiresAt == null || !expiresAt.isAfter(now)) return "EXPIRED";
        return "ACTIVE";
    }

    public static String noteProblem(String text) {
        if (text == null || text.isBlank()) return "Write a note first";
        if (text.trim().length() > 1000) return "The note is too long (1000 characters at most)";
        return null;
    }

    /** The name shown in history for something a broker did. */
    public static String actor(String label) { return "Broker: " + (label == null ? "" : label.trim()); }
}
