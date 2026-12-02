package za.co.handyflow.platform.creative.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Month and money rules for retainers. Pure. Amounts exclude VAT. */
public final class CreRetainerRules {

    private CreRetainerRules() {}

    public static final int MONTHS_SHOWN = 24;

    public static LocalDate monthStart(LocalDate d) { return d.withDayOfMonth(1); }

    /** "2026-11" or "2026-11-15" read as the first day of that month; null when it is not a month. */
    public static LocalDate parsePeriod(String s) {
        if (s == null) return null;
        try {
            String t = s.trim();
            return YearMonth.parse(t.length() > 7 ? t.substring(0, 7) : t).atDay(1);
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    public static String periodKey(LocalDate period) { return YearMonth.from(period).toString(); }

    public static String label(LocalDate period) {
        return period.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + period.getYear();
    }

    /** A month can be invoiced only once it has ended, so every hour of it is in. */
    public static boolean closed(LocalDate period, LocalDate today) {
        return !period.plusMonths(1).isAfter(today);
    }

    /** The month falls within the retainer's start month and end month (both included). */
    public static boolean inTerm(LocalDate period, LocalDate start, LocalDate end) {
        if (period.isBefore(monthStart(start))) return false;
        return end == null || !period.isAfter(monthStart(end));
    }

    public static String state(LocalDate end, LocalDate today) {
        return end != null && end.isBefore(today) ? "ENDED" : "ACTIVE";
    }

    /** Hours beyond the included hours; zero when no allowance was set (no allowance means nothing is "extra"). */
    public static BigDecimal overageHours(BigDecimal included, BigDecimal used) {
        if (included == null) return BigDecimal.ZERO;
        BigDecimal over = used.subtract(included);
        return over.signum() > 0 ? over : BigDecimal.ZERO;
    }

    /** Extra hours at the overage rate; zero when no rate was set. */
    public static BigDecimal overageAmount(BigDecimal overageHours, BigDecimal rate) {
        if (rate == null) return BigDecimal.ZERO.setScale(2);
        return overageHours.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /** Hours were over the allowance but no rate was set, so they cannot be charged. */
    public static boolean overageUnpriced(BigDecimal overageHours, BigDecimal rate) {
        return rate == null && overageHours.signum() > 0;
    }

    /** Finished months in the term (within the 24 shown) that have no invoice yet. */
    public static List<LocalDate> unbilled(LocalDate start, LocalDate end, LocalDate today, java.util.Set<LocalDate> billed) {
        List<LocalDate> out = new ArrayList<>();
        for (LocalDate m : months(start, end, today)) {
            if (inTerm(m, start, end) && closed(m, today) && !billed.contains(m)) out.add(m);
        }
        return out;
    }

    /** The months to show, oldest first: from the start month (at most 24 months back) up to this month or the end month. */
    public static List<LocalDate> months(LocalDate start, LocalDate end, LocalDate today) {
        LocalDate last = monthStart(end != null && end.isBefore(today) ? end : today);
        LocalDate first = monthStart(start);
        LocalDate earliest = last.minusMonths(MONTHS_SHOWN - 1L);
        if (first.isBefore(earliest)) first = earliest;
        List<LocalDate> out = new ArrayList<>();
        for (LocalDate m = first; !m.isAfter(last); m = m.plusMonths(1)) out.add(m);
        return out;
    }
}
