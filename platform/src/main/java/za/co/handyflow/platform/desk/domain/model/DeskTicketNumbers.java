package za.co.handyflow.platform.desk.domain.model;

import java.util.regex.Pattern;

/**
 * Ticket references: PREFIX-YYYY-NNNNNN, for example HD-2026-000123. The prefix is the company's choice (default HD);
 * the counter restarts each year. Pure rules, no I/O. The counter itself lives in the database so two tickets created
 * at once cannot share a number; this class only checks and formats.
 * <p>
 * Tickets created before this format (TKT-0001 and so on) keep their numbers for good.
 */
public final class DeskTicketNumbers {

    public static final String DEFAULT_PREFIX = "HD";
    private static final Pattern PREFIX = Pattern.compile("^[A-Z]{2,6}$");
    private static final Pattern CURRENT_FORMAT = Pattern.compile("^[A-Z]{2,6}-\\d{4}-\\d{6,}$");

    private DeskTicketNumbers() {}

    /** The prefix upper-cased and trimmed, or null when it is not 2 to 6 letters. */
    public static String cleanPrefix(String raw) {
        if (raw == null) return null;
        String p = raw.strip().toUpperCase(java.util.Locale.ROOT);
        return PREFIX.matcher(p).matches() ? p : null;
    }

    /** Message when the prefix cannot be used, otherwise null. */
    public static String prefixProblem(String raw) {
        return cleanPrefix(raw) == null ? "The ticket prefix must be 2 to 6 letters (for example HD or SUP)." : null;
    }

    /** HD-2026-000123. The sequence must be at least 1; it grows past six digits rather than wrapping. */
    public static String format(String prefix, int year, long sequence) {
        String p = cleanPrefix(prefix);
        if (p == null) throw new IllegalArgumentException("Invalid ticket prefix");
        if (year < 2000 || year > 9999) throw new IllegalArgumentException("Invalid year");
        if (sequence < 1) throw new IllegalArgumentException("Sequence must be at least 1");
        return "%s-%04d-%06d".formatted(p, year, sequence);
    }

    /** True for references in the current format (as opposed to older TKT-0001 numbers). */
    public static boolean isCurrentFormat(String number) {
        return number != null && CURRENT_FORMAT.matcher(number).matches();
    }
}
