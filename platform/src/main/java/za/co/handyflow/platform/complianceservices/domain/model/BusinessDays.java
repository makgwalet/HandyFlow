package za.co.handyflow.platform.complianceservices.domain.model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.function.Predicate;

/** South African business days: Monday to Friday, except public holidays. Pure; the caller says which dates are holidays. */
public final class BusinessDays {
    private BusinessDays() {}

    public static boolean isBusinessDay(LocalDate d, Predicate<LocalDate> holiday) {
        return d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY && !holiday.test(d);
    }

    /** The date itself when it is a business day, otherwise the last business day before it (how SARS moves a due date). */
    public static LocalDate onOrBefore(LocalDate d, Predicate<LocalDate> holiday) {
        LocalDate x = d;
        while (!isBusinessDay(x, holiday)) x = x.minusDays(1);
        return x;
    }

    public static LocalDate onOrAfter(LocalDate d, Predicate<LocalDate> holiday) {
        LocalDate x = d;
        while (!isBusinessDay(x, holiday)) x = x.plusDays(1);
        return x;
    }

    /** The last business day of a month (how an eFiled VAT201 is due). */
    public static LocalDate lastOfMonth(YearMonth m, Predicate<LocalDate> holiday) {
        return onOrBefore(m.atEndOfMonth(), holiday);
    }

    /** {@code n} business days after a date; the day itself is day 0. */
    public static LocalDate plus(LocalDate d, int n, Predicate<LocalDate> holiday) {
        LocalDate x = d;
        int left = n;
        while (left > 0) {
            x = x.plusDays(1);
            if (isBusinessDay(x, holiday)) left--;
        }
        return x;
    }
}
