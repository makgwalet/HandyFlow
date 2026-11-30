package za.co.handyflow.platform.invoicing.domain.model;

import java.util.Locale;

/** What a bounce means for the next email to that address. Pure. */
public final class EmailBounceRules {
    private EmailBounceRules() {}

    public static final String HARD = "HARD", SOFT = "SOFT", COMPLAINT = "COMPLAINT";
    public static final int MAX_REASON = 300;

    /** A provider's or person's word for the bounce as one of our three kinds; anything unknown is treated as soft (not blocking). */
    public static String kindOf(String raw) {
        if (raw == null) return SOFT;
        String s = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return switch (s) {
            case "HARD", "HARD_BOUNCE", "PERMANENT", "INVALID", "NO_SUCH_USER", "UNKNOWN_USER" -> HARD;
            case "COMPLAINT", "SPAM", "SPAM_COMPLAINT", "ABUSE" -> COMPLAINT;
            default -> SOFT;
        };
    }

    /** Only an address that cannot receive mail, or whose owner complained, stops automatic mail. */
    public static boolean blocksSending(String kind) { return HARD.equals(kind) || COMPLAINT.equals(kind); }

    /** The address as stored and compared. Null when it is not an address. */
    public static String normalise(String email) {
        if (!EmailOutboxRules.deliverable(email)) return null;
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static String reason(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String one = raw.replaceAll("\\s+", " ").trim();
        return one.length() <= MAX_REASON ? one : one.substring(0, MAX_REASON - 3) + "...";
    }

    /** One line for the person looking at the invoice. */
    public static String label(String kind) {
        return switch (kind == null ? "" : kind) {
            case HARD -> "Address does not exist";
            case COMPLAINT -> "Marked as spam";
            default -> "Could not be delivered (temporary)";
        };
    }
}
