package za.co.handyflow.platform.accounting.domain.rules;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * The earlier period a report is compared with (audit section 5: "no comparative periods"). PRIOR_PERIOD is the period of
 * the same length that ends the day before this one starts; PRIOR_YEAR is the same dates a year earlier, and a period that
 * ends on the last day of a month ends on the last day of that month a year earlier too (28 Feb 2027 is compared with
 * 29 Feb 2024's year-end, not 28 Feb). Pure.
 */
public final class ReportPeriodRules {

    public static final String PRIOR_PERIOD = "PRIOR_PERIOD";
    public static final String PRIOR_YEAR = "PRIOR_YEAR";

    private ReportPeriodRules() {}

    /** The most months the monthly summary will return in one call. */
    public static final int MAX_SUMMARY_MONTHS = 36;

    /** Why a monthly summary of this many months cannot be made, or null. A count of zero or less is simply an empty summary. */
    public static String summaryMonthsProblem(int months) {
        return months > MAX_SUMMARY_MONTHS ? "Ask for at most " + MAX_SUMMARY_MONTHS + " months" : null;
    }

    public static String comparisonProblem(LocalDate from, LocalDate to, String compare) {
        if (from == null || to == null) return "Choose the dates of the report";
        if (from.isAfter(to)) return "The report must start on or before the day it ends";
        if (!PRIOR_PERIOD.equals(compare) && !PRIOR_YEAR.equals(compare)) return "Compare with PRIOR_PERIOD or PRIOR_YEAR";
        return null;
    }

    /** The {from, to} of the period to compare with. Call only when {@link #comparisonProblem} is null. */
    public static LocalDate[] previous(LocalDate from, LocalDate to, String compare) {
        if (PRIOR_YEAR.equals(compare)) {
            LocalDate prevTo = to.minusYears(1);
            if (to.getDayOfMonth() == to.lengthOfMonth()) prevTo = prevTo.withDayOfMonth(prevTo.lengthOfMonth());
            return new LocalDate[]{from.minusYears(1), prevTo};
        }
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        LocalDate prevTo = from.minusDays(1);
        return new LocalDate[]{prevTo.minusDays(days - 1), prevTo};
    }
}
