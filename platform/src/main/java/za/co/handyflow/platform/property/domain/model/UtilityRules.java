package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Meter and utility sums (PR-27). Pure, so the cents can be tested without a database. */
public final class UtilityRules {
    private UtilityRules() {}

    /** Units used between two readings. Null when the new reading is lower than the old one (a reset or a typing mistake). */
    public static BigDecimal consumption(BigDecimal previous, BigDecimal current) {
        if (previous == null || current == null || current.compareTo(previous) < 0) return null;
        return current.subtract(previous).setScale(3, RoundingMode.HALF_UP);
    }

    /** Rate times units, plus the fixed monthly charge, rounded to cents. */
    public static BigDecimal amount(BigDecimal consumption, BigDecimal rate, BigDecimal basic) {
        BigDecimal usage = consumption.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        return usage.add(basic == null ? BigDecimal.ZERO : basic).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Shares a bill between units. The shares always add up to the bill to the cent: rounding left-overs go, one cent at a time, to the largest shares.
     * If every weight is zero the bill is shared equally.
     */
    public static List<BigDecimal> apportion(BigDecimal total, List<BigDecimal> weights) {
        int n = weights.size();
        List<BigDecimal> out = new ArrayList<>();
        if (n == 0) return out;
        BigDecimal sum = weights.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BigDecimal> w = sum.signum() == 0 ? weights.stream().map(x -> BigDecimal.ONE).toList() : weights;
        BigDecimal wsum = w.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal given = BigDecimal.ZERO;
        for (BigDecimal x : w) {
            BigDecimal share = total.multiply(x).divide(wsum, 2, RoundingMode.DOWN);
            out.add(share);
            given = given.add(share);
        }
        int cents = total.subtract(given).movePointRight(2).intValueExact();
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        order.sort((a, b) -> w.get(b).compareTo(w.get(a)) != 0 ? w.get(b).compareTo(w.get(a)) : Integer.compare(a, b));
        for (int k = 0; k < cents; k++) { int i = order.get(k % n); out.set(i, out.get(i).add(new BigDecimal("0.01"))); }
        return out;
    }
}
