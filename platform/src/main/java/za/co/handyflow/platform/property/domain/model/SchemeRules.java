package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Rules for community scheme levies (PR-32). Pure. */
public final class SchemeRules {
    private SchemeRules() {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** Participation quotas must add up to 100% before levies are raised, or part of the budget would be lost or charged twice. Null when they do. */
    public static String quotaProblem(List<BigDecimal> quotas) {
        if (quotas.isEmpty()) return "Add the scheme's members first.";
        BigDecimal sum = quotas.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.subtract(HUNDRED).abs().compareTo(new BigDecimal("0.0001")) > 0)
            return "The participation quotas add up to " + sum.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%, not 100%. Fix them before raising levies.";
        return null;
    }

    /** The month's share of a yearly amount. Months 1 to 11 are a twelfth rounded down to the cent; month 12 takes the rest, so the year adds up exactly. */
    public static BigDecimal monthAmount(BigDecimal annual, int month) {
        BigDecimal base = annual.divide(BigDecimal.valueOf(12), 2, RoundingMode.DOWN);
        return month == 12 ? annual.subtract(base.multiply(BigDecimal.valueOf(11))).setScale(2) : base;
    }

    /** What a member owes: charges less receipts. Positive is owing; negative is in credit. */
    public static BigDecimal balance(BigDecimal charges, BigDecimal receipts) { return charges.subtract(receipts).setScale(2); }

    /** Whole months in arrears, from the balance and the usual monthly levy. 0 when nothing is owing or there is no levy. */
    public static int monthsInArrears(BigDecimal balance, BigDecimal monthlyLevy) {
        if (balance == null || balance.signum() <= 0 || monthlyLevy == null || monthlyLevy.signum() <= 0) return 0;
        return balance.divide(monthlyLevy, 0, RoundingMode.CEILING).intValue();
    }

    public static String specialProblem(BigDecimal total, String reason) {
        if (total == null || total.signum() <= 0) return "Enter the special levy amount.";
        if (reason == null || reason.trim().length() < 5) return "Write what the special levy is for (and the meeting that approved it).";
        return null;
    }
}
