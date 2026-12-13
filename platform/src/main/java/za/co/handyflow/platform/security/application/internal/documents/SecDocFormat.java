package za.co.handyflow.platform.security.application.internal.documents;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * How numbers, money, dates and times read on Security documents. Moments are always shown in the company's own zone,
 * which the caller passes in (from {@code BusinessCalendar}); nothing here reads the server's zone.
 */
public final class SecDocFormat {

    private SecDocFormat() {}

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_SHORT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter ISSUED = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm z", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    public static String date(LocalDate d) { return d == null ? "" : DATE.format(d); }

    /** "Mon 7 Dec". */
    public static String dayShort(LocalDate d) { return d == null ? "" : DATE_SHORT.format(d); }

    public static String dateTime(Instant at, ZoneId zone) { return at == null ? "" : DATE_TIME.format(at.atZone(zone)); }

    public static String date(Instant at, ZoneId zone) { return at == null ? "" : DATE.format(at.atZone(zone)); }

    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    /** "2 Nov". */
    public static String dayMonth(Instant at, ZoneId zone) { return at == null ? "" : DAY_MONTH.format(at.atZone(zone)); }

        public static String time(Instant at, ZoneId zone) { return at == null ? "" : TIME.format(at.atZone(zone)); }

    /** "7 Dec 2026, 14:05 SAST": the issue stamp. */
    public static String issued(Instant at, ZoneId zone) { return at == null ? "" : ISSUED.format(at.atZone(zone)); }

    /** "R 1,234.56"; negative amounts as "-R 12.00". */
    public static String rand(long cents) {
        String s = String.format(Locale.ROOT, "%,.2f", Math.abs(cents) / 100.0);
        return (cents < 0 ? "-R " : "R ") + s;
    }

    /** Hours to two decimals without trailing zeros: 12, 7.5, 3.25. */
    public static String hours(BigDecimal h) {
        if (h == null) return "0";
        BigDecimal v = h.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        if (v.scale() < 0) v = v.setScale(0);
        java.text.DecimalFormat df = new java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols.getInstance(Locale.ROOT));
        return df.format(v);
    }

    public static String hours(double h) { return hours(BigDecimal.valueOf(h)); }

    /** "96.4%"; NaN as "0%". */
    public static String pct(double p) {
        if (Double.isNaN(p) || Double.isInfinite(p)) return "0%";
        double r = Math.round(p * 10) / 10.0;
        return (r == Math.floor(r) ? String.format(Locale.ROOT, "%.0f", r) : String.format(Locale.ROOT, "%.1f", r)) + "%";
    }

    /** Whole number with thousands separators. */
    public static String count(long n) { return String.format(Locale.ROOT, "%,d", n); }

    /** "45 min", "2 h 05 min", "3 d 4 h"; empty when either end is missing or the end is earlier. */
    public static String between(Instant from, Instant to) {
        if (from == null || to == null || to.isBefore(from)) return "";
        Duration d = Duration.between(from, to);
        long mins = d.toMinutes();
        if (mins < 60) return mins + " min";
        if (mins < 48 * 60) return (mins / 60) + " h " + String.format(Locale.ROOT, "%02d", mins % 60) + " min";
        return (mins / 1440) + " d " + ((mins % 1440) / 60) + " h";
    }

    /** "1 checkpoint", "3 checkpoints". */
    public static String plural(long n, String one, String many) { return count(n) + " " + (n == 1 ? one : many); }

    /** Coordinates to 5 decimals (about 1 m). */
    public static String coords(BigDecimal lat, BigDecimal lng) {
        if (lat == null || lng == null) return "";
        return lat.setScale(5, RoundingMode.HALF_UP).toPlainString() + ", " + lng.setScale(5, RoundingMode.HALF_UP).toPlainString();
    }
}
