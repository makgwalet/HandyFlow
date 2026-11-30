package za.co.handyflow.platform.shared.document;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * South African document formatting: {@code R 38 199.15}, {@code 23 November 2026}.
 * Groups use a non-breaking space so an amount never splits across two lines.
 */
public final class DocumentFormat {

    private DocumentFormat() {}

    private static final char NBSP = ' ';
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private static final ThreadLocal<String> FOREIGN = new ThreadLocal<>();

    /** Runs the work with money written as {@code USD 1 234.50} (the given code) instead of rand. The code applies on this thread only. */
    public static <T> T inCurrency(String code, java.util.function.Supplier<T> work) {
        String before = FOREIGN.get();
        FOREIGN.set(code == null || code.isBlank() || "ZAR".equals(code) ? null : code);
        try { return work.get(); } finally { if (before == null) FOREIGN.remove(); else FOREIGN.set(before); }
    }

    /** The code of the currency money is written in now: ZAR unless the work runs inside {@link #inCurrency}. */
    public static String currencyCode() {
        String c = FOREIGN.get();
        return c == null ? "ZAR" : c;
    }

    /** {@code R 1 234.50}; negatives as {@code −R 1 234.50}; null as {@code R 0.00}. In a foreign currency: {@code USD 1 234.50}. */
    public static String money(BigDecimal value) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
        boolean negative = v.signum() < 0;
        String foreign = FOREIGN.get();
        return (negative ? "−" : "") + (foreign == null ? "R" : foreign) + NBSP + number(v.abs(), 2);
    }

    /** A plain figure with space grouping and the given decimals, e.g. a unit price. */
    public static String number(BigDecimal value, int decimals) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.ENGLISH);
        s.setGroupingSeparator(NBSP);
        s.setDecimalSeparator('.');
        DecimalFormat f = new DecimalFormat(decimals == 0 ? "#,##0" : "#,##0." + "0".repeat(decimals), s);
        f.setRoundingMode(RoundingMode.HALF_UP);
        return f.format(value == null ? BigDecimal.ZERO : value);
    }

    /** Quantity without trailing zeros: 2, 12, 36, 1.5. */
    public static String qty(BigDecimal value) {
        if (value == null) return "0";
        BigDecimal v = value.stripTrailingZeros();
        return v.scale() < 0 ? v.setScale(0).toPlainString() : v.toPlainString();
    }

    /** A VAT or discount rate: 15%, 0%, 7.5%. */
    public static String percent(BigDecimal rate) {
        return qty(rate) + "%";
    }

    public static String date(LocalDate d) { return d == null ? "" : d.format(DATE); }

    public static String shortDate(LocalDate d) { return d == null ? "" : d.format(SHORT); }
}
