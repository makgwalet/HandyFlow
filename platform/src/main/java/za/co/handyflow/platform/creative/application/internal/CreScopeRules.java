package za.co.handyflow.platform.creative.application.internal;

import java.math.BigDecimal;
import java.util.Set;

/** Rules for revision allowances and scope changes. Pure. */
public final class CreScopeRules {

    private CreScopeRules() {}

    /** Scope changes can be raised and decided while the job is live: not delivered, invoiced or cancelled. */
    public static boolean open(String jobStatus) {
        return !Set.of("DELIVERED", "INVOICED", "CANCELLED").contains(jobStatus);
    }

    /** A revision round is over the allowance when the quote set one and this round is beyond it. No allowance set means no limit. */
    public static boolean overAllowance(Integer included, int round) {
        return included != null && round > included;
    }

    /** Rounds left in the allowance, never below zero; null when no allowance was set. */
    public static Integer remaining(Integer included, int used) {
        return included == null ? null : Math.max(0, included - used);
    }

    /** Only a proposed change can be decided. */
    public static boolean decidable(String status) {
        return "PROPOSED".equals(status);
    }

    /** What the job earns: the quote plus approved scope changes. Null when there is neither. */
    public static BigDecimal revenue(BigDecimal quoted, BigDecimal approvedExtra) {
        BigDecimal extra = approvedExtra == null ? BigDecimal.ZERO : approvedExtra;
        if (quoted == null && extra.signum() == 0) return null;
        return (quoted == null ? BigDecimal.ZERO : quoted).add(extra);
    }
}
