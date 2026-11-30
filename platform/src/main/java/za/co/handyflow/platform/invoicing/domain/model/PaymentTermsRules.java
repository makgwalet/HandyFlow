package za.co.handyflow.platform.invoicing.domain.model;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a company's payment terms, which are typed as free text, into a due-date rule. Pure.
 * "30", "Net 30", "30 days", "30 days from end of month", "EOM", "COD", "due on receipt" are understood.
 * A number followed by % is a deposit, never the days ("50% deposit, balance 30 days" is 30 days).
 */
public final class PaymentTermsRules {
    private PaymentTermsRules() {}

    public static final int DEFAULT_DAYS = 30, MAX_DAYS = 365;

    /** {@code afterMonthEnd}: the days count from the end of the invoice's month, not from its date. */
    public record Terms(int days, boolean afterMonthEnd, boolean understood) {}

    private static final Terms DEFAULT = new Terms(DEFAULT_DAYS, false, false);
    private static final Pattern IMMEDIATE = Pattern.compile("\\b(cod|cash on delivery|on receipt|upon receipt|immediate(ly)?|up ?front|prepaid|pro ?forma|cash sale)\\b");
    private static final Pattern MONTH_END = Pattern.compile("\\b(end of (the )?month|month[- ]?end|eom)\\b");
    private static final Pattern NET = Pattern.compile("\\bnett?\\s*-?\\s*(\\d{1,4})\\b");
    private static final Pattern DAYS = Pattern.compile("(\\d{1,4})\\s*(?:calendar\\s+)?days?\\b");
    private static final Pattern BARE = Pattern.compile("^\\s*(\\d{1,4})\\s*$");

    public static Terms parse(String raw) {
        if (raw == null || raw.isBlank()) return DEFAULT;
        String s = raw.toLowerCase(Locale.ROOT);
        boolean eom = MONTH_END.matcher(s).find();
        Integer days = lastGroup(NET, s);
        if (days == null) days = lastGroup(DAYS, s);
        if (days == null) {
            Matcher b = BARE.matcher(s);
            if (b.find()) days = Integer.parseInt(b.group(1));
        }
        if (days != null) {
            if (days > MAX_DAYS) return DEFAULT;
            return new Terms(days, eom, true);
        }
        if (eom) return new Terms(0, true, true);
        if (IMMEDIATE.matcher(s).find()) return new Terms(0, false, true);
        return DEFAULT;
    }

    public static LocalDate dueDate(Terms t, LocalDate issued) {
        LocalDate base = t.afterMonthEnd() ? YearMonth.from(issued).atEndOfMonth() : issued;
        return base.plusDays(t.days());
    }

    public static final int MAX_TEXT = 100;

    /** Why customer terms cannot be saved, or null when they are fine. Blank means "clear them" and is fine. */
    public static String problem(String raw) {
        if (raw == null || raw.isBlank()) return null;
        if (raw.trim().length() > MAX_TEXT) return "Payment terms can be at most " + MAX_TEXT + " characters";
        if (!parse(raw).understood()) return "Payment terms not understood. Try \"14 days\", \"30 days from end of month\" or \"COD\"";
        return null;
    }

    private static Integer lastGroup(Pattern p, String s) {
        Matcher m = p.matcher(s);
        Integer out = null;
        while (m.find()) out = Integer.parseInt(m.group(1));
        return out;
    }
}
