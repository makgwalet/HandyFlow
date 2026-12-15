package za.co.handyflow.platform.bookingagency.domain.model;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * The rules for a customer who moves or cancels their own booking from the private link in their email. Pure, so it is tested without a
 * database. Times are the client's own wall-clock time, the same as the booking's.
 */
public final class SelfServiceRules {

    private SelfServiceRules() {}

    /** The customer may change a booking until this many hours before it starts, unless configured otherwise. */
    public static final int DEFAULT_CUTOFF_HOURS = 24;
    public static final int MAX_CUTOFF_HOURS = 24 * 30;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern TOKEN = Pattern.compile("^[A-Za-z0-9_-]{32}$");

    /** 32 characters from 24 random bytes: the key in the customer's link. */
    public static String newToken() {
        byte[] b = new byte[24];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** Cheap shape check so junk never reaches the database. */
    public static boolean looksLikeToken(String t) {
        return t != null && TOKEN.matcher(t).matches();
    }

    /** Keeps the cut-off in a sensible range. Missing or negative means the default. */
    public static int cutoff(Integer configured) {
        if (configured == null || configured < 0) return DEFAULT_CUTOFF_HOURS;
        return Math.min(configured, MAX_CUTOFF_HOURS);
    }

    /** A booking can be changed while it is waiting or confirmed and starts at least {@code cutoffHours} from now. */
    public static boolean canChange(String status, LocalDateTime start, LocalDateTime now, int cutoffHours) {
        if (!"CONFIRMED".equals(status) && !"PENDING".equals(status)) return false;
        return !now.plus(Duration.ofHours(cutoffHours)).isAfter(start);
    }

    /** One sentence for the customer about the cut-off. */
    public static String cutoffText(int cutoffHours) {
        if (cutoffHours <= 0) return "You can change or cancel until the booking starts.";
        if (cutoffHours % 24 == 0) {
            int days = cutoffHours / 24;
            return "You can change or cancel up to " + (days == 1 ? "1 day" : days + " days") + " before the booking.";
        }
        return "You can change or cancel up to " + (cutoffHours == 1 ? "1 hour" : cutoffHours + " hours") + " before the booking.";
    }

    /** The customer's reason, trimmed and cut to {@code max} characters. Blank gives null. */
    public static String cleanText(String s, int max) {
        if (s == null) return null;
        String t = s.replaceAll("[\\r\\n\\t]+", " ").trim();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(0, max).trim() : t;
    }

    /** The reason stored on a booking the customer cancelled. */
    public static String cancelReason(String customerNote) {
        String note = cleanText(customerNote, 300);
        return note == null ? "Cancelled by the customer" : "Cancelled by the customer: " + note;
    }
}
