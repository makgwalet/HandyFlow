package za.co.handyflow.platform.fuel.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The tank's weighted-average cost when a receipt is reversed (audit E6). Reversing used to remove the litres but leave the cost, so a
 * mistyped price (R220 instead of R22.00 a litre) stayed in the tank's cost for good and skewed every later margin and stock value.
 */
public final class FuelWacRules {
    private FuelWacRules() {}

    /**
     * Cost per litre of what is left once the receipt's litres are taken out at the receipt's own landed price:
     * {@code (level x wac - litres x landed) / (level - litres)}.
     * <ul>
     *   <li>No litres left, or no current cost: the cost is unchanged (the next receipt sets it afresh).</li>
     *   <li>The result would be negative (later receipts or adjustments moved the cost a long way): unchanged, and the caller should log it.</li>
     * </ul>
     * Returns the new cost, or {@code currentWac} when it cannot be unwound.
     */
    public static BigDecimal unwind(BigDecimal levelBefore, BigDecimal currentWac, BigDecimal litres, BigDecimal landedPrice) {
        if (currentWac == null || landedPrice == null || litres == null || levelBefore == null) return currentWac;
        BigDecimal left = levelBefore.subtract(litres);
        if (left.signum() <= 0) return currentWac;
        BigDecimal value = levelBefore.multiply(currentWac).subtract(litres.multiply(landedPrice));
        if (value.signum() < 0) return currentWac;
        return value.divide(left, 4, RoundingMode.HALF_UP);
    }

    /** True when {@link #unwind} could not change the cost although there is fuel left, so a person should look at it. */
    public static boolean couldNotUnwind(BigDecimal levelBefore, BigDecimal currentWac, BigDecimal litres, BigDecimal landedPrice) {
        if (currentWac == null || landedPrice == null || litres == null || levelBefore == null) return false;
        BigDecimal left = levelBefore.subtract(litres);
        return left.signum() > 0 && levelBefore.multiply(currentWac).subtract(litres.multiply(landedPrice)).signum() < 0;
    }
}
