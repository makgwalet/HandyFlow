package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Rules for the firm's time and budget report. Pure, so tested without Spring. Hours only: no rates are held, so no value of time is worked out. */
public final class TimeReportRules {
    private TimeReportRules() {}

    public static final int MAX_DAYS = 1100;
    /** Stand-ins for "no limit", so the queries never carry a null date. */
    public static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);
    public static final LocalDate LATEST = LocalDate.of(2999, 12, 31);

    /** Both dates or neither; the start not after the end; no more than about three years. */
    public static String periodProblem(LocalDate from, LocalDate to) {
        if (from == null && to == null) return null;
        if (from == null || to == null) return "Give both the start and the end of the period, or neither";
        if (from.isAfter(to)) return "The start of the period must not be after its end";
        if (ChronoUnit.DAYS.between(from, to) > MAX_DAYS) return "The period can be at most three years";
        return null;
    }

    public static boolean overBudget(BigDecimal hoursToDate, BigDecimal budgetHours) {
        return budgetHours != null && budgetHours.signum() > 0 && hoursToDate.compareTo(budgetHours) > 0;
    }
}
