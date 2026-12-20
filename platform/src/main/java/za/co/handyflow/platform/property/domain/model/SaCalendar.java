package za.co.handyflow.platform.property.domain.model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * South African business days for statutory notice periods (CPA s14, Rental Housing Act). A business day is Monday to Friday that is not a
 * public holiday. The fixed holidays and Easter are worked out here (a holiday on a Sunday moves to the Monday, Public Holidays Act); one-off
 * holidays such as election days come from the platform's holiday table and are passed in. Some tribunals skip 16 December to 1 January;
 * that is an option, off by default.
 */
public final class SaCalendar {

    private final Set<LocalDate> extra;
    private final boolean festiveClosure;

    private SaCalendar(Set<LocalDate> extra, boolean festiveClosure) {
        this.extra = extra;
        this.festiveClosure = festiveClosure;
    }

    public static SaCalendar standard() { return new SaCalendar(Set.of(), false); }

    public SaCalendar withExtraHolidays(Set<LocalDate> dates) {
        Set<LocalDate> all = new HashSet<>(extra);
        all.addAll(dates);
        return new SaCalendar(all, festiveClosure);
    }

    public SaCalendar withFestiveClosure() { return new SaCalendar(extra, true); }

    /** The national public holidays of a year, with the Sunday-to-Monday rule applied. */
    public static Set<LocalDate> holidays(int year) {
        LocalDate easter = easter(year);
        Set<LocalDate> out = new HashSet<>();
        LocalDate[] fixed = {
                LocalDate.of(year, 1, 1), LocalDate.of(year, 3, 21), LocalDate.of(year, 4, 27), LocalDate.of(year, 5, 1),
                LocalDate.of(year, 6, 16), LocalDate.of(year, 8, 9), LocalDate.of(year, 9, 24), LocalDate.of(year, 12, 16),
                LocalDate.of(year, 12, 25), LocalDate.of(year, 12, 26)};
        for (LocalDate d : fixed) {
            out.add(d);
            if (d.getDayOfWeek() == DayOfWeek.SUNDAY) out.add(d.plusDays(1));
        }
        out.add(easter.minusDays(2));   // Good Friday
        out.add(easter.plusDays(1));    // Family Day
        return out;
    }

    /** Easter Sunday (anonymous Gregorian algorithm). */
    static LocalDate easter(int year) {
        int a = year % 19, b = year / 100, c = year % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7, m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31, day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }

    public boolean isHoliday(LocalDate d) { return extra.contains(d) || holidays(d.getYear()).contains(d); }

    public boolean isBusinessDay(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        if (w == DayOfWeek.SATURDAY || w == DayOfWeek.SUNDAY) return false;
        if (isHoliday(d)) return false;
        if (festiveClosure) {
            int m = d.getMonthValue(), day = d.getDayOfMonth();
            if ((m == 12 && day >= 16) || (m == 1 && day == 1)) return false;
        }
        return true;
    }

    /** The date n business days after d (d itself is not counted). */
    public LocalDate plus(LocalDate d, int n) {
        LocalDate x = d;
        int counted = 0;
        while (counted < n) {
            x = x.plusDays(1);
            if (isBusinessDay(x)) counted++;
        }
        return x;
    }

    /** Business days after {@code from} up to and including {@code to} (the first day is excluded, the last included). Zero when to is not after from. */
    public int between(LocalDate from, LocalDate to) {
        int n = 0;
        for (LocalDate x = from.plusDays(1); !x.isAfter(to); x = x.plusDays(1)) if (isBusinessDay(x)) n++;
        return n;
    }

    /** The nth business day counting back from {@code d} inclusive (n = 1 is d itself when d is a business day). */
    public LocalDate nthBusinessDayBack(LocalDate d, int n) {
        LocalDate x = d;
        int counted = 0;
        while (true) {
            if (isBusinessDay(x)) {
                counted++;
                if (counted == n) return x;
            }
            x = x.minusDays(1);
        }
    }
}
