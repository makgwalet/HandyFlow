package za.co.handyflow.platform.measures.application;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/** The periods a person can pick, in the days of the company. A period that is still running ends today, and is compared with the same part of the one before. */
public enum Periods {
    TODAY("Today", "yesterday"), THIS_WEEK("This week", "the same days last week"), LAST_WEEK("Last week", "the week before"),
    THIS_MONTH("This month", "the same days last month"), LAST_MONTH("Last month", "the month before"),
    THIS_QUARTER("This quarter", "the same days last quarter"), LAST_QUARTER("Last quarter", "the quarter before"),
    THIS_YEAR("This year", "the same days last year"), LAST_YEAR("Last year", "the year before"), LAST_30_DAYS("Last 30 days", "the 30 days before");

    static final int MOST_DAYS = 3700;

    public final String label, against;

    Periods(String label, String against) { this.label = label; this.against = against; }

    /** @param comparison what it is compared with, in words */
    public record Range(LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo, String label, String comparison) {}

    public static Periods of(String s) {
        if (s == null || s.isBlank()) return THIS_MONTH;
        try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw refuse("There is no period called " + s + "."); }
    }

    /** @param whole compare with all of the period before, also when this one is still running */
    public Range on(LocalDate today, boolean whole) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), month = today.withDayOfMonth(1), year = today.withDayOfYear(1);
        LocalDate quarter = month.minusMonths((month.getMonthValue() - 1) % 3);
        return switch (this) {
            case TODAY -> range(today, today, today.minusDays(1), today.minusDays(1));
            case THIS_WEEK -> range(monday, today, monday.minusWeeks(1), whole ? monday.minusDays(1) : today.minusWeeks(1));
            case LAST_WEEK -> range(monday.minusWeeks(1), monday.minusDays(1), monday.minusWeeks(2), monday.minusWeeks(1).minusDays(1));
            case THIS_MONTH -> running(month, today, month.minusMonths(1), whole);
            case LAST_MONTH -> range(month.minusMonths(1), month.minusDays(1), month.minusMonths(2), month.minusMonths(1).minusDays(1));
            case THIS_QUARTER -> running(quarter, today, quarter.minusMonths(3), whole);
            case LAST_QUARTER -> range(quarter.minusMonths(3), quarter.minusDays(1), quarter.minusMonths(6), quarter.minusMonths(3).minusDays(1));
            case THIS_YEAR -> range(year, today, year.minusYears(1), whole ? year.minusDays(1) : today.minusYears(1));
            case LAST_YEAR -> range(year.minusYears(1), year.minusDays(1), year.minusYears(2), year.minusYears(1).minusDays(1));
            case LAST_30_DAYS -> range(today.minusDays(29), today, today.minusDays(59), today.minusDays(30));
        };
    }

    /** As many days into the period before, but not beyond its end: 31 March is compared with all of February. */
    private Range running(LocalDate from, LocalDate today, LocalDate before, boolean whole) {
        LocalDate same = before.plusMonths(ChronoUnit.MONTHS.between(from, today.withDayOfMonth(1)));
        LocalDate to = same.withDayOfMonth(Math.min(today.getDayOfMonth(), same.lengthOfMonth()));
        if (whole) return new Range(from, today, before, from.minusDays(1), label, this == THIS_MONTH ? "all of last month" : "all of last quarter");
        return range(from, today, before, to);
    }

    private Range range(LocalDate from, LocalDate to, LocalDate pf, LocalDate pt) { return new Range(from, to, pf, pt, label, against); }

    /** Two days that somebody chose, compared with as many days before them. */
    public static Range chosen(LocalDate from, LocalDate to) {
        if (from == null || to == null) throw refuse("Choose the first and the last day.");
        if (to.isBefore(from)) throw refuse("The last day is before the first day.");
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days > MOST_DAYS) throw refuse("Choose at most ten years.");
        return new Range(from, to, from.minusDays(days), from.minusDays(1), from + " to " + to, "the " + days + " days before");
    }

    static HandyFlowException refuse(String why) { return new HandyFlowException(why, HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED"); }
}
