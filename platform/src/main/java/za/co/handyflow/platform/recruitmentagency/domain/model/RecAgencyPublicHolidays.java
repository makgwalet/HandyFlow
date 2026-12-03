package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.util.HashSet;
import java.util.Set;

/**
 * South African public holidays under the Public Holidays Act: the fixed dates, Good Friday and Family Day (Easter Monday), and the
 * Monday after any holiday that falls on a Sunday. One-off holidays declared by the President (an election day, say) cannot be known
 * in advance, so a timesheet can mark extra days as public holidays itself.
 */
public final class RecAgencyPublicHolidays {
    private RecAgencyPublicHolidays() {}

    public static boolean isHoliday(LocalDate d) {
        return of(d.getYear()).contains(d);
    }

    public static Set<LocalDate> of(int year) {
        Set<LocalDate> fixed = new HashSet<>();
        fixed.add(LocalDate.of(year, Month.JANUARY, 1));    // New Year's Day
        fixed.add(LocalDate.of(year, Month.MARCH, 21));     // Human Rights Day
        fixed.add(LocalDate.of(year, Month.APRIL, 27));     // Freedom Day
        fixed.add(LocalDate.of(year, Month.MAY, 1));        // Workers' Day
        fixed.add(LocalDate.of(year, Month.JUNE, 16));      // Youth Day
        fixed.add(LocalDate.of(year, Month.AUGUST, 9));     // National Women's Day
        fixed.add(LocalDate.of(year, Month.SEPTEMBER, 24)); // Heritage Day
        fixed.add(LocalDate.of(year, Month.DECEMBER, 16));  // Day of Reconciliation
        fixed.add(LocalDate.of(year, Month.DECEMBER, 25));  // Christmas Day
        fixed.add(LocalDate.of(year, Month.DECEMBER, 26));  // Day of Goodwill

        Set<LocalDate> all = new HashSet<>(fixed);
        for (LocalDate h : fixed) if (h.getDayOfWeek() == DayOfWeek.SUNDAY) all.add(h.plusDays(1));
        LocalDate easter = easterSunday(year);
        all.add(easter.minusDays(2)); // Good Friday
        all.add(easter.plusDays(1));  // Family Day
        return all;
    }

    /** Easter Sunday (Gregorian calendar, the "anonymous" algorithm). */
    static LocalDate easterSunday(int year) {
        int a = year % 19, b = year / 100, c = year % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7, m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31, day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }
}
