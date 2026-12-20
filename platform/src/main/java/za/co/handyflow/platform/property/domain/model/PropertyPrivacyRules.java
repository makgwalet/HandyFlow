package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Small POPIA and approval rules with no database in them (PR-8). */
public final class PropertyPrivacyRules {
    private PropertyPrivacyRules() {}

    /** Shows the date-of-birth part and the last two digits, hides the rest: 8001015009087 becomes 800101*****87. */
    public static String maskId(String id) {
        if (id == null || id.isBlank()) return null;
        String s = id.trim();
        if (s.length() <= 8) return "*".repeat(s.length());
        int keepFront = s.length() == 13 ? 6 : 2;
        int keepBack = 2;
        return s.substring(0, keepFront) + "*".repeat(s.length() - keepFront - keepBack) + s.substring(s.length() - keepBack);
    }

    /** The last day a lease that ended on {@code leaseEnd} may be kept with personal details: leaseEnd plus the retention years. */
    public static LocalDate keepUntil(LocalDate leaseEnd, int retentionYears) {
        return leaseEnd.plusYears(retentionYears);
    }

    /**
     * A lease's personal details may be anonymised when it is no longer active, was not anonymised before, its retention
     * period is over and nothing is still owing on the account.
     */
    public static boolean dueForAnonymising(String status, LocalDate leaseEnd, boolean alreadyAnonymised, int retentionYears,
                                            LocalDate today, boolean openCharges) {
        if (alreadyAnonymised || openCharges || leaseEnd == null) return false;
        if ("ACTIVE".equals(status)) return false;
        return keepUntil(leaseEnd, retentionYears).isBefore(today);
    }

    /** Whether a change needs a second person to approve it. A null limit means the rule is off. */
    public static boolean overLimit(BigDecimal limit, BigDecimal amount) {
        return limit != null && amount != null && amount.compareTo(limit) > 0;
    }

    /** A rent change needs approval only when the rule is on and the rent really changes. */
    public static boolean rentChangeNeedsApproval(boolean ruleOn, BigDecimal current, BigDecimal proposed) {
        return ruleOn && proposed != null && current != null && current.compareTo(proposed) != 0;
    }

    /** The rent after a renewal: the new rent if one is given, otherwise the current rent plus the lease's yearly increase (if it has one). */
    public static BigDecimal renewedRent(BigDecimal current, BigDecimal escalationRate, BigDecimal requested) {
        if (requested != null) return requested;
        if (current != null && escalationRate != null && escalationRate.signum() > 0)
            return current.multiply(BigDecimal.ONE.add(escalationRate.divide(new BigDecimal("100"), 6, java.math.RoundingMode.HALF_UP))).setScale(2, java.math.RoundingMode.HALF_UP);
        return current;
    }

    /** The rent after an increase: the new rent if one is given, otherwise the current rent plus the percentage. Null when neither is given. */
    public static BigDecimal escalatedRent(BigDecimal current, BigDecimal percent, BigDecimal requested) {
        if (requested != null) return requested;
        if (current != null && percent != null) return current.multiply(BigDecimal.ONE.add(percent.divide(new BigDecimal("100"), 6, java.math.RoundingMode.HALF_UP))).setScale(2, java.math.RoundingMode.HALF_UP);
        return null;
    }
}
