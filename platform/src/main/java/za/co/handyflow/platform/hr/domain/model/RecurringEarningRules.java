package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Recurring taxable earnings (regular allowances): what may be entered and when one applies. Pure.
 * <p>
 * An allowance is paid with every pay from its start date until its end date, and is part of that month's remuneration, so PAYE, UIF and SDL are
 * worked on it as on salary. Whether a given payment is a taxable allowance at all, and how it is treated, is for the company's tax adviser.
 */
public final class RecurringEarningRules {

    private RecurringEarningRules() {}

    public static final String ACTIVE = "ACTIVE", PAUSED = "PAUSED", CANCELLED = "CANCELLED";
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("10000000");
    public static final int MAX_DAYS_AHEAD = 366;

    /** Null when an allowance may be entered. */
    public static String addProblem(String description, BigDecimal amount, LocalDate start, LocalDate end, String basis, LocalDate today,
                                    LocalDate employmentStart, boolean forSelf) {
        if (forSelf) return "You cannot enter an allowance for yourself. Ask another payroll user.";
        if (description == null || description.isBlank()) return "Describe the allowance (for example, \"Cell phone allowance\").";
        if (description.trim().length() > 200) return "The description is too long (200 characters at most).";
        if (amount == null || amount.signum() <= 0) return "Enter the amount paid each month.";
        if (amount.scale() > 2) return "Use at most two decimals for the amount.";
        if (amount.compareTo(MAX_AMOUNT) > 0) return "That amount is too large.";
        if (start == null) return "Say from which pay it starts.";
        if (start.isAfter(today.plusDays(MAX_DAYS_AHEAD))) return "That date is more than a year away. Check the year.";
        if (employmentStart != null && start.isBefore(employmentStart.withDayOfMonth(1))) return "An allowance cannot start before the employee did (" + employmentStart + ").";
        if (end != null && end.isBefore(start)) return "It cannot end before it starts.";
        if (end != null && end.isAfter(today.plusDays(MAX_DAYS_AHEAD * 5L))) return "That end date is too far away. Check the year.";
        String b = basis == null ? "" : basis.trim();
        if (b.length() < 5) return "Name what the allowance rests on (the contract, letter or policy), so it can be found later.";
        if (b.length() > 300) return "The basis is too long (300 characters at most).";
        return null;
    }

    public static String reasonProblem(String reason) {
        if (reason == null || reason.trim().length() < 5) return "Give the reason.";
        return reason.trim().length() > 300 ? "The reason is too long (300 characters at most)." : null;
    }

    public static String amountProblem(BigDecimal amount, String reason) {
        if (amount == null || amount.signum() <= 0) return "Enter the amount paid each month.";
        if (amount.scale() > 2) return "Use at most two decimals for the amount.";
        if (amount.compareTo(MAX_AMOUNT) > 0) return "That amount is too large.";
        return reasonProblem(reason);
    }

    public static String statusChangeProblem(String from, String to, String reason) {
        if (CANCELLED.equals(from)) return "This allowance has been cancelled and cannot be changed.";
        if (from.equals(to)) return "It is already " + to.toLowerCase() + ".";
        if (PAUSED.equals(to) && !ACTIVE.equals(from)) return "Only an active allowance can be paused.";
        if (ACTIVE.equals(to) && !PAUSED.equals(from)) return "Only a paused allowance can be resumed.";
        return reasonProblem(reason);
    }

    /** Whether an allowance applies to a pay whose period is {@code periodStart} to {@code periodEnd}: started by the end, not ended before the start. */
    public static boolean appliesTo(String status, LocalDate start, LocalDate end, LocalDate periodStart, LocalDate periodEnd) {
        if (!ACTIVE.equals(status)) return false;
        if (start.isAfter(periodEnd)) return false;
        return end == null || !end.isBefore(periodStart);
    }
}
