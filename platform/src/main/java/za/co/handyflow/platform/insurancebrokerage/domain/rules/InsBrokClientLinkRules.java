package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

/** Rules for a client's private link. The secret is 256 random bits; only its SHA-256 is stored. */
public final class InsBrokClientLinkRules {
    private InsBrokClientLinkRules() {}

    public static final List<Integer> DAYS = List.of(7, 30, 90);
    public static final int LABEL_MAX = 100;
    private static final Pattern TOKEN = Pattern.compile("^[0-9a-f]{64}$");

    public static boolean tokenFormatOk(String token) { return token != null && TOKEN.matcher(token).matches(); }

    public static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** The first problem with a new link, or null. The label is optional and only a reminder for staff. */
    public static String problem(String label, Integer days) {
        if (days == null || !DAYS.contains(days)) return "The link can last 7, 30 or 90 days";
        if (label != null && !label.isBlank()) {
            if (label.trim().length() > LABEL_MAX) return "The name is too long (" + LABEL_MAX + " characters at most)";
            if (InsBrokRules.looksLikeIdNumber(label)) return "Do not put an identity number in the name";
        }
        return null;
    }

    /** ACTIVE, EXPIRED or REVOKED. */
    public static String state(Instant expiresAt, Instant revokedAt, Instant now) {
        if (revokedAt != null) return "REVOKED";
        if (expiresAt == null || !expiresAt.isAfter(now)) return "EXPIRED";
        return "ACTIVE";
    }

    /** What the client may see of a policy: a quote is not shown. */
    public static boolean policyVisible(String status) { return status != null && !"QUOTE".equals(status); }

    /** What the client may see of an invoice: a draft is not shown. */
    public static boolean invoiceVisible(String status) { return status != null && !"DRAFT".equals(status); }
}
