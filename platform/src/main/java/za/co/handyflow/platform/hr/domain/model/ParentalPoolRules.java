package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/**
 * Parental leave shared between two parents. HR sets the pool of days for the family and each parent's share; the days are only put on a balance when HR
 * presses "Put on balance". The size of the pool is HR's figure from the company's rule or agreement and no statutory number is held here. Pure.
 */
public final class ParentalPoolRules {

    private ParentalPoolRules() {}

    public static final int MAX_PARENTS = 2;
    public static final BigDecimal MAX_DAYS = new BigDecimal("365");
    private static final Pattern THIRTEEN_DIGITS = Pattern.compile("\\d{13}");

    public static String labelProblem(String label) {
        if (label == null || label.isBlank()) return "Give the pool a label, for example the family's surname.";
        if (label.trim().length() > 80) return "The label is at most 80 characters.";
        if (THIRTEEN_DIGITS.matcher(label.replaceAll("[\\s-]", "")).find()) return "Leave ID numbers out of the label. Do not put a child's name or ID there either.";
        return null;
    }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason, so it can be explained later." : null;
    }

    public static String totalProblem(BigDecimal total) {
        if (total == null || total.signum() <= 0) return "Enter the number of days the family may take between them.";
        return total.compareTo(MAX_DAYS) > 0 ? "That is more than a year of days. Check the figure." : null;
    }

    /**
     * @param total        the pool's days
     * @param others       what the other parent already has
     * @param applied      what has already been put on this person's balance
     * @param newMember    true when this person is not yet in the pool
     * @param members      how many people are in the pool now
     */
    public static String allocationProblem(BigDecimal total, BigDecimal others, BigDecimal days, BigDecimal applied, boolean newMember, int members) {
        if (days == null || days.signum() < 0) return "Enter the number of days for this person (0 or more).";
        if (days.compareTo(MAX_DAYS) > 0) return "That is more than a year of days. Check the figure.";
        if (newMember && members >= MAX_PARENTS) return "A pool is shared by at most two people.";
        BigDecimal rest = nz(total).subtract(nz(others));
        if (days.compareTo(rest) > 0) return "Only " + plain(rest) + " days of the pool are left for this person.";
        if (days.compareTo(nz(applied)) < 0) return plain(applied) + " days are already on this person's balance. Take them off the balance with an adjustment first, then lower the share.";
        return null;
    }

    /** What the next "Put on balance" adds: the share not yet on the balance (never negative). */
    public static BigDecimal toApply(BigDecimal allocated, BigDecimal applied) {
        BigDecimal d = nz(allocated).subtract(nz(applied));
        return d.signum() < 0 ? BigDecimal.ZERO : d.setScale(2, RoundingMode.HALF_UP);
    }

    /** The pool's total may not be lowered below what the parents already hold. */
    public static String lowerTotalProblem(BigDecimal newTotal, BigDecimal allocatedTogether) {
        return newTotal != null && newTotal.compareTo(nz(allocatedTogether)) < 0
                ? "The parents already hold " + plain(allocatedTogether) + " days between them. Lower a share first." : null;
    }

    public static BigDecimal left(BigDecimal total, BigDecimal allocatedTogether) { return nz(total).subtract(nz(allocatedTogether)).setScale(2, RoundingMode.HALF_UP); }

    static String plain(BigDecimal v) { return nz(v).stripTrailingZeros().toPlainString(); }
    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
