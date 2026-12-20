package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Rules for recovering building operating costs from commercial tenants at year end (PR-29). Pure. */
public final class RecoveryRules {
    private RecoveryRules() {}

    public record Item(BigDecimal amount, boolean recoverable) {}

    private static BigDecimal r2(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    /** Only items marked recoverable go into the pool. */
    public static BigDecimal recoverableTotal(List<Item> items) {
        BigDecimal t = BigDecimal.ZERO;
        for (Item i : items) if (i.recoverable() && i.amount() != null) t = t.add(i.amount());
        return r2(t);
    }

    /**
     * A tenant's share in percent. By area: its floor area over the whole lettable area, so vacant space stays with the landlord.
     * By lease percentage: the percentage written in the lease. Returns null when it cannot be worked out.
     */
    public static BigDecimal sharePercent(String basis, BigDecimal leasePercent, BigDecimal leaseArea, BigDecimal totalArea) {
        if ("AREA".equals(basis)) {
            if (leaseArea == null || leaseArea.signum() <= 0 || totalArea == null || totalArea.signum() <= 0) return null;
            if (leaseArea.compareTo(totalArea) > 0) return null;
            return leaseArea.multiply(BigDecimal.valueOf(100)).divide(totalArea, 4, RoundingMode.HALF_UP);
        }
        return leasePercent == null ? null : leasePercent.setScale(4, RoundingMode.HALF_UP);
    }

    public static BigDecimal shareAmount(BigDecimal pool, BigDecimal sharePercent) {
        return r2(pool.multiply(sharePercent).divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP));
    }

    /** What to charge: the shortfall, held to the cap (a percentage of the estimates billed) when there is one. Never negative. */
    public static BigDecimal charge(BigDecimal trueUp, BigDecimal billed, BigDecimal capPercent) {
        if (trueUp == null || trueUp.signum() <= 0) return BigDecimal.ZERO.setScale(2);
        if (capPercent == null) return r2(trueUp);
        BigDecimal room = r2(billed.multiply(capPercent).divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP));
        return trueUp.compareTo(room) > 0 ? room : r2(trueUp);
    }

    public static String outcome(BigDecimal trueUp, BigDecimal charge) {
        if (trueUp.signum() < 0) return "REFUND_DUE";
        if (charge.signum() > 0) return "CHARGE";
        return "NIL";
    }

    /** The shares of all leases may not add up to more than 100%. Returns a message, or null. */
    public static String sharesProblem(List<BigDecimal> sharePercents) {
        BigDecimal t = BigDecimal.ZERO;
        for (BigDecimal s : sharePercents) if (s != null) t = t.add(s);
        return t.compareTo(new BigDecimal("100.0001")) > 0 ? "The tenants' shares add up to more than 100% (" + t.setScale(2, RoundingMode.HALF_UP) + "%). Fix the areas or percentages." : null;
    }
}
