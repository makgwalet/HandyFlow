package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** Pure rules for the practice profitability figures. There are no staff cost figures anywhere in Bookkeeping, so none are claimed. */
public final class BkProfitRules {

    private BkProfitRules() {}

    public static final int DEFAULT_DAYS = 90;
    public static final int MAX_DAYS = 800;

    /** Share of the time's value at standard rates that was actually billed, as a percent with one decimal; null when there was no billable time. */
    public static BigDecimal realisationPct(BigDecimal billedValue, BigDecimal timeValue) {
        if (timeValue == null || timeValue.signum() <= 0) return null;
        return billedValue.multiply(BigDecimal.valueOf(100)).divide(timeValue, 1, RoundingMode.HALF_UP);
    }

    /** What the practice invoiced (before VAT) for each hour it logged; null when no hours were logged. */
    public static BigDecimal revenuePerHour(BigDecimal invoiced, BigDecimal hours) {
        if (hours == null || hours.signum() <= 0) return null;
        return invoiced.divide(hours, 2, RoundingMode.HALF_UP);
    }

    /** Null when the range can be used. */
    public static String rangeProblem(LocalDate from, LocalDate to) {
        if (from == null || to == null) return "Choose both dates.";
        if (to.isBefore(from)) return "The end date is before the start date.";
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) > MAX_DAYS) return "Choose a range of at most " + MAX_DAYS + " days.";
        return null;
    }
}
