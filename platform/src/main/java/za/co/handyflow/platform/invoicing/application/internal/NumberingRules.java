package za.co.handyflow.platform.invoicing.application.internal;

import java.util.List;
import java.util.Optional;

/**
 * How invoice, quote and credit note numbers are written, and what may be changed. The format mirrors
 * {@code TenantNumberingEngine.next}: {tenant code}-{type code}[-{year}]-{number padded}. Pure.
 */
public final class NumberingRules {
    private NumberingRules() {}

    public record Series(String documentType, String label, String defaultTypeCode) {}

    public static final List<Series> SERIES = List.of(
            new Series("INVOICE", "Invoices", "INV"), new Series("QUOTE", "Quotes", "QT"), new Series("CREDIT_NOTE", "Credit notes", "CN"));

    /** What the engine uses when the company has not set anything. */
    public static final int DEFAULT_PADDING = 5;
    public static final boolean DEFAULT_INCLUDE_YEAR = false;
    public static final long MAX_NUMBER = 999_999_999L;

    public static Optional<Series> series(String documentType) {
        return SERIES.stream().filter(s -> s.documentType().equals(documentType)).findFirst();
    }

    /** The number as it will be written. {@code prefixOverride}, when set, replaces "{tenant code}-{type code}". */
    public static String format(String tenantCode, String typeCode, String prefixOverride, int padding, boolean includeYear, int year, long number) {
        String prefix = prefixOverride != null ? prefixOverride : tenantCode + "-" + typeCode;
        String n = String.format("%0" + padding + "d", number);
        return includeYear ? prefix + "-" + year + "-" + n : prefix + "-" + n;
    }

    /** Type codes are 1 to 6 capital letters or digits. */
    public static String cleanTypeCode(String s) { return s == null ? null : s.trim().toUpperCase(java.util.Locale.ROOT); }

    public static String typeCodeProblem(String typeCode) {
        if (typeCode == null || !typeCode.matches("[A-Z0-9]{1,6}")) return "The code must be 1 to 6 letters or digits, for example INV.";
        return null;
    }

    public static String paddingProblem(int padding) {
        return padding < 3 || padding > 10 ? "The number must have between 3 and 10 digits." : null;
    }

    /**
     * Whether the next number may be set. It can only go up: lowering it would reissue numbers already used. {@code lastUsed} is the
     * last number given out; {@code next} is the one the person wants next. Null means fine.
     */
    public static String nextProblem(long lastUsed, long next, int padding) {
        if (next < 1) return "The next number must be at least 1.";
        if (next > MAX_NUMBER) return "The next number is too large.";
        if (String.valueOf(next).length() > padding) return "The next number has more digits than the number is padded to; allow more digits first.";
        if (next - 1 < lastUsed) return "The next number must be higher than the last one used (" + lastUsed + "), or numbers would be used twice.";
        return null;
    }
}
