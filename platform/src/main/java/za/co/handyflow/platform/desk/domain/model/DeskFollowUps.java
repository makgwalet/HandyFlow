package za.co.handyflow.platform.desk.domain.model;

/** Wording for a follow-up ticket created from a customer's reply to a closed or long-resolved ticket. Pure, no I/O. */
public final class DeskFollowUps {

    static final int MAX_SUBJECT = 200;
    static final int MAX_DESCRIPTION = 10000;
    private static final String PREFIX = "Follow-up: ";

    private DeskFollowUps() {}

    /** "Follow-up: " plus the original subject, cut to fit. Not repeated when the subject already starts that way. */
    public static String subject(String original) {
        String base = original == null ? "" : original.strip();
        if (base.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) return cut(base, MAX_SUBJECT);
        return cut((PREFIX + base).strip(), MAX_SUBJECT);
    }

    /** Points back to the old ticket and carries the customer's reply. Identical input gives identical output. */
    public static String description(String originalNumber, String originalStatus, String reply) {
        String head = "Follow-up to ticket " + originalNumber + " (" + originalStatus + " when the customer replied).\n\nCustomer reply:\n";
        String body = reply == null ? "" : reply;
        return cut(head + body, MAX_DESCRIPTION);
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
