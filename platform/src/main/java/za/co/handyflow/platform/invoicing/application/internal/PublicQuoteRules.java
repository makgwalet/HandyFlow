package za.co.handyflow.platform.invoicing.application.internal;

/**
 * What the public quote page accepts from the client. Typing a name is the acceptance, so it must be a real
 * name, and anything typed is cleaned before it is stored or shown to staff.
 */
public final class PublicQuoteRules {

    private PublicQuoteRules() {}

    public static final int MAX_NAME = 200;
    public static final int MAX_REASON = 500;

    /** A trimmed single-line name of 2 to 200 characters. */
    public static String cleanName(String raw) {
        String n = singleLine(raw);
        if (n.length() < 2) throw new IllegalArgumentException("Please type your full name to accept this quote.");
        if (n.length() > MAX_NAME) throw new IllegalArgumentException("That name is too long.");
        return n;
    }

    /** A trimmed reason, or null when none was given. Longer than 500 characters is refused, not cut. */
    public static String cleanReason(String raw) {
        if (raw == null) return null;
        String r = raw.replaceAll("[\\p{Cntrl}&&[^\\n]]", "").trim();
        if (r.isEmpty()) return null;
        if (r.length() > MAX_REASON) throw new IllegalArgumentException("The reason is too long (500 characters at most).");
        return r;
    }

    private static String singleLine(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
    }
}
