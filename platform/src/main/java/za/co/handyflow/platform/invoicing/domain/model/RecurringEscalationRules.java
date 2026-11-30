package za.co.handyflow.platform.invoicing.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** The yearly price increase on a recurring schedule: when it is due, what a price becomes, when the next one is, and what may be set. Pure. */
public final class RecurringEscalationRules {
    private RecurringEscalationRules() {}

    public static final BigDecimal MAX_PERCENT = new BigDecimal("100");
    public static final int MAX_YEARS_AHEAD = 5;

    /** The increase is due on the first run on or after its date. */
    public static boolean due(LocalDate nextEscalationOn, LocalDate occurrenceDay) {
        return nextEscalationOn != null && occurrenceDay != null && !occurrenceDay.isBefore(nextEscalationOn);
    }

    /** A price raised by the percentage, to the cent. */
    public static BigDecimal raise(BigDecimal price, BigDecimal percent) {
        BigDecimal factor = BigDecimal.ONE.add(percent.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
        return price.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }

    /** The anniversary after {@code occurrenceDay}: one year on from the date just applied, then a year more until it is in the future. */
    public static LocalDate nextAfter(LocalDate anniversary, LocalDate occurrenceDay) {
        int years = 1;
        LocalDate next = anniversary.plusYears(years);
        while (!next.isAfter(occurrenceDay)) next = anniversary.plusYears(++years);
        return next;
    }

    /**
     * What is wrong with a request to set (or clear) the increase, or null. Both blank clears it.
     * {@code variableHours}: contracts priced by the hour change their rate instead.
     */
    public static String problem(BigDecimal percent, LocalDate firstOn, LocalDate today, boolean variableHours, String status) {
        if ("CANCELLED".equals(status) || "COMPLETED".equals(status)) return "A " + status.toLowerCase() + " schedule cannot be changed.";
        if (percent == null && firstOn == null) return null;
        if (variableHours) return "A variable-hours contract is priced by the hour: change its rate instead.";
        if (percent == null) return "Enter the percentage of the increase.";
        if (percent.signum() <= 0 || percent.compareTo(MAX_PERCENT) > 0) return "The increase must be more than 0% and at most 100%.";
        if (percent.scale() > 2 && percent.stripTrailingZeros().scale() > 2) return "Use at most two decimals for the percentage.";
        if (firstOn == null) return "Choose the date of the first increase.";
        if (!firstOn.isAfter(today)) return "The date of the first increase must be in the future.";
        if (firstOn.isAfter(today.plusYears(MAX_YEARS_AHEAD))) return "The date of the first increase can be at most " + MAX_YEARS_AHEAD + " years away.";
        return null;
    }
}
