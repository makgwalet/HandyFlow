package za.co.handyflow.platform.internalaudit.application.internal;

import java.math.BigDecimal;

/** Capacity planning rules (V1139). Pure logic. Days are whole or half days. */
public final class CapacityRules {
    private CapacityRules() {}
    public static final String INVALID_CODE = "INVALID_CAPACITY";
    public static final BigDecimal MAX_AVAILABLE = new BigDecimal("366"), MAX_BUDGET = new BigDecimal("1000");
    /** At or above this share of available days an auditor is shown as full. */
    public static final BigDecimal FULL_AT = new BigDecimal("0.9");

    /** Null when the number of days is allowed. {@code zeroAllowed} is false for allocations (a zero removes one instead). */
    public static String daysProblem(BigDecimal days, BigDecimal max, boolean zeroAllowed) {
        if (days == null) return "Give a number of days.";
        if (days.signum() < 0 || (!zeroAllowed && days.signum() == 0) || days.compareTo(max) > 0)
            return "Days must be " + (zeroAllowed ? "0" : "more than 0") + " to " + max.stripTrailingZeros().toPlainString() + ".";
        if (days.remainder(new BigDecimal("0.5")).signum() != 0) return "Use whole or half days.";
        return null;
    }

    /** UNSET (no capacity given), OVER, FULL or OK. */
    public static String loadStatus(BigDecimal available, BigDecimal allocated) {
        if (available == null) return allocated.signum() > 0 ? "UNSET" : "OK";
        int c = allocated.compareTo(available);
        if (c > 0) return "OVER";
        if (available.signum() > 0 && allocated.compareTo(available.multiply(FULL_AT)) >= 0) return "FULL";
        return "OK";
    }

    /** NO_BUDGET, UNSTAFFED (budget but nobody allocated), UNDER, MATCHED or OVER. */
    public static String entryStatus(BigDecimal budget, BigDecimal allocated) {
        if (budget == null) return "NO_BUDGET";
        if (allocated.signum() == 0) return budget.signum() > 0 ? "UNSTAFFED" : "MATCHED";
        int c = allocated.compareTo(budget);
        return c < 0 ? "UNDER" : c == 0 ? "MATCHED" : "OVER";
    }
}
