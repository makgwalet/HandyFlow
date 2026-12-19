package za.co.handyflow.platform.property.application.document;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Print formats shared by every Property document, so a statement, receipt and notice never disagree.
 *
 * <ul>
 *   <li>Money: {@code R12,345.67}; negatives with a true minus sign {@code −R8,950.00} (U+2212, present in Liberation Sans);
 *       null prints an em dash. Decision PR-D9 picks this style platform-wide; change it here only.</li>
 *   <li>Dates: tables {@code 1 Dec 2026}; body text {@code 1 December 2026}; issue stamps in SAST.</li>
 * </ul>
 * No glyph outside Liberation Sans is ever produced (no ticks, arrows or scissors).
 */
public final class PropertyDocFormat {

    public static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH);

    private PropertyDocFormat() {}

    public static String money(BigDecimal amount) {
        if (amount == null) return "—";
        BigDecimal v = amount.setScale(2, RoundingMode.HALF_UP);
        DecimalFormat f = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        String body = "R" + f.format(v.abs());
        return v.signum() < 0 ? "\u2212" + body : body;
    }

    /** Money for a payment column: shows the amount as a negative (credit) and blank for zero/null. */
    public static String credit(BigDecimal amount) {
        if (amount == null || amount.signum() == 0) return "";
        return money(amount.abs().negate());
    }

    /** Blank for zero/null, otherwise money. Used for sparse columns. */
    public static String moneyOrBlank(BigDecimal amount) {
        return amount == null || amount.signum() == 0 ? "" : money(amount);
    }

    public static String date(LocalDate d) { return d == null ? "—" : SHORT.format(d); }

    public static String longDate(LocalDate d) { return d == null ? "—" : LONG.format(d); }

    public static String month(LocalDate d) { return d == null ? "—" : MONTH.format(d); }

    public static String issued(Instant at) { return "Issued " + STAMP.format(at.atZone(SAST)) + " SAST"; }

    /** 6.15% from 0.0615 or 6.15 (values above 1 are taken as percentages). */
    public static String percent(BigDecimal rate) {
        if (rate == null) return "—";
        BigDecimal pct = rate.compareTo(BigDecimal.ONE) <= 0 ? rate.movePointRight(2) : rate;
        return pct.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
    }

    /** Masks all but the last four characters: "·········6083". */
    public static String mask(String id) {
        if (id == null || id.isBlank()) return "—";
        String t = id.strip();
        int keep = Math.min(4, t.length());
        return "\u00B7".repeat(Math.max(0, t.length() - keep)) + t.substring(t.length() - keep);
    }

    /** Groups a SHA-256 hex digest as two 16-character blocks for the footer. */
    public static String fingerprint(String sha256Hex) {
        if (sha256Hex == null || sha256Hex.length() < 32) return null;
        return sha256Hex.substring(0, 16) + " " + sha256Hex.substring(16, 32);
    }
}
