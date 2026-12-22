package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The taxable share of one employee's travel allowance, when it is not the tax year's. The screens and the API speak in percent; payroll keeps and uses
 * a fraction. No percentage is supplied here: whoever sets one answers for it.
 */
public final class TravelElectionRules {

    private TravelElectionRules() {}

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Why a percentage cannot be used, or null. A blank percentage is allowed: it removes the election. */
    public static String percentProblem(BigDecimal percent) {
        if (percent == null) return null;
        if (percent.signum() <= 0 || percent.compareTo(HUNDRED) > 0) return "The taxable share must be more than 0 and not more than 100 percent.";
        if (percent.stripTrailingZeros().scale() > 2) return "Use at most two decimal places for the taxable share.";
        return null;
    }

    /** Percent to the fraction payroll keeps; null stays null. */
    public static BigDecimal toFraction(BigDecimal percent) {
        return percent == null ? null : percent.divide(HUNDRED, 4, RoundingMode.HALF_UP);
    }

    /** The stored fraction as a percent for display; null stays null. */
    public static BigDecimal toPercent(BigDecimal fraction) {
        return fraction == null ? null : fraction.multiply(HUNDRED).setScale(2, RoundingMode.HALF_UP);
    }

    /** What payroll uses for a person: their own share if they have one, else the tax year's. */
    public static BigDecimal resolve(BigDecimal own, BigDecimal taxYearShare) {
        return own != null ? own : taxYearShare;
    }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason for the change, so it can be explained later." : null;
    }
}
