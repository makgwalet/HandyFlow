package za.co.handyflow.platform.bookings.domain.model;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.regex.Pattern;

/** Rules for bookings made on the public page. Pure, so they can be tested. */
public final class OnlineBookingRules {

    private OnlineBookingRules() {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern TOKEN = Pattern.compile("^[A-Za-z0-9_-]{32}$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@<>\"',;]+@[^\\s@<>\"',;]+\\.[^\\s@<>\"',;]{2,}$");
    private static final Pattern PHONE = Pattern.compile("^[0-9+()\\-\\s]{7,20}$");

    /** The private key in a customer's manage link: 24 random bytes, 32 characters, safe in a URL. */
    public static String newToken() {
        byte[] b = new byte[24];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** Cheap shape check so junk never reaches the database. */
    public static boolean looksLikeToken(String t) {
        return t != null && TOKEN.matcher(t).matches();
    }

    /** The hidden "website" box on the form. People never fill it in; scripts do. */
    public static boolean isBot(String honeypot) {
        return honeypot != null && !honeypot.isBlank();
    }

    public static String cleanEmail(String e) {
        return e == null ? "" : e.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public static String cleanText(String s, int max) {
        if (s == null) return null;
        String t = s.replaceAll("[\\p{Cntrl}&&[^\\n]]", " ").strip();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** What is wrong with the details a customer typed, in words they can act on, or null when they are fine. */
    public static String problem(String name, String email, String phone, boolean consent) {
        if (name == null || name.isBlank()) return "Please enter your name.";
        if (name.trim().length() > 120) return "That name is too long.";
        String e = cleanEmail(email);
        if (e.isEmpty() || e.length() > 160 || !EMAIL.matcher(e).matches()) return "Please enter a valid email address so we can send your confirmation.";
        if (phone != null && !phone.isBlank() && !PHONE.matcher(phone.trim()).matches()) return "That phone number does not look right.";
        if (!consent) return "Please tick the box to agree that we may use your details for this booking.";
        return null;
    }

    /** A customer can cancel their own booking up to {@code cutoffHours} before it starts, while it is still waiting or confirmed. */
    public static boolean canCancel(String status, LocalDateTime start, LocalDateTime now, int cutoffHours) {
        if (!"PENDING".equals(status) && !"CONFIRMED".equals(status)) return false;
        return !now.isAfter(start.minusHours(Math.max(0, cutoffHours)));
    }

    /** The sentence shown beside the cancel button. */
    public static String cutoffText(int cutoffHours) {
        if (cutoffHours <= 0) return "You can cancel at any time before your appointment starts.";
        if (cutoffHours % 24 == 0) {
            int d = cutoffHours / 24;
            return "You can cancel online up to " + d + (d == 1 ? " day" : " days") + " before your appointment. After that, please contact us.";
        }
        return "You can cancel online up to " + cutoffHours + (cutoffHours == 1 ? " hour" : " hours") + " before your appointment. After that, please contact us.";
    }

    /** How long until the booking starts, for messages like "starts in 3 hours". */
    public static Duration until(LocalDateTime start, LocalDateTime now) {
        return Duration.between(now, start);
    }

    /** A service is on the public page only when it is in use and the owner has not hidden it. */
    public static boolean offeredOnline(boolean active, boolean bookableOnline) {
        return active && bookableOnline;
    }
}
