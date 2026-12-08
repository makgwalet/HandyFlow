package za.co.handyflow.platform.internalaudit.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** Pure rules for the audit time log and for comparing planned days with days worked. */
public final class TimeRules {
    private TimeRules() {}

    public static final String CODE = "AUDIT_TIME";
    public static final int HOURS_PER_DAY = 8, EDIT_WINDOW_DAYS = 90;
    public static final double OVER_TOLERANCE = 0.10;
    public enum Load { NO_PLAN, NOT_STARTED, WITHIN, OVER }

    /** Null when the entry may be logged. {@code hoursAlreadyThatDay} is what the same person already logged for that date. */
    public static String entryProblem(BigDecimal hours, LocalDate workDate, LocalDate today, String engagementStatus, BigDecimal hoursAlreadyThatDay) {
        if (hours == null || hours.signum() <= 0) return "Give the hours worked.";
        if (hours.remainder(new BigDecimal("0.25")).signum() != 0) return "Hours go in quarter-hour steps.";
        if (workDate == null) return "Give the date worked.";
        if (workDate.isAfter(today)) return "Time cannot be logged for a future date.";
        if (workDate.isBefore(today.minusDays(EDIT_WINDOW_DAYS))) return "Time older than " + EDIT_WINDOW_DAYS + " days cannot be logged.";
        if ("CLOSED".equals(engagementStatus)) return "This engagement is closed.";
        BigDecimal total = hours.add(hoursAlreadyThatDay == null ? BigDecimal.ZERO : hoursAlreadyThatDay);
        return total.compareTo(BigDecimal.valueOf(24)) > 0 ? "That would be more than 24 hours on one day." : null;
    }

    /** Only the person who logged it removes it, while it is inside the window and the engagement is open. */
    public static String removeProblem(boolean isOwner, LocalDate workDate, LocalDate today, String engagementStatus) {
        if (!isOwner) return "Only the person who logged the time can remove it.";
        if ("CLOSED".equals(engagementStatus)) return "This engagement is closed.";
        return workDate.isBefore(today.minusDays(EDIT_WINDOW_DAYS)) ? "Time older than " + EDIT_WINDOW_DAYS + " days can no longer be changed." : null;
    }

    public static BigDecimal days(BigDecimal hours) { return hours.divide(BigDecimal.valueOf(HOURS_PER_DAY), 1, RoundingMode.HALF_UP); }

    /** Planned days against days worked. A figure to look at, not a verdict. */
    public static Load load(BigDecimal plannedDays, BigDecimal workedHours) {
        if (plannedDays == null || plannedDays.signum() <= 0) return workedHours != null && workedHours.signum() > 0 ? Load.OVER : Load.NO_PLAN;
        if (workedHours == null || workedHours.signum() == 0) return Load.NOT_STARTED;
        BigDecimal limit = plannedDays.multiply(BigDecimal.valueOf(HOURS_PER_DAY)).multiply(BigDecimal.valueOf(1 + OVER_TOLERANCE));
        return workedHours.compareTo(limit) > 0 ? Load.OVER : Load.WITHIN;
    }
}
