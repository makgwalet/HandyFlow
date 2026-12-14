package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;

/** The rules of a subcontract order, free of Spring so they are tested alone. */
public final class SubcontractRules {

    private SubcontractRules() {}

    /** From issue until it is cancelled, the order's amount less what claims have already billed counts as committed. */
    private static final Set<String> COMMITTING = Set.of("ISSUED", "COMPLETE");

    public static BigDecimal money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal total(List<BigDecimal> lineAmounts) {
        BigDecimal t = BigDecimal.ZERO;
        for (BigDecimal a : lineAmounts) t = t.add(money(a));
        return money(t);
    }

    /** What the order should have committed on the project now. Never below zero. */
    public static BigDecimal desiredCommitment(String status, BigDecimal amount, BigDecimal billedNet) {
        if (status == null || !COMMITTING.contains(status)) return money(BigDecimal.ZERO);
        return money(money(amount).subtract(money(billedNet)).max(BigDecimal.ZERO));
    }

    /**
     * As above, but a COMPLETE order has no more work to claim, so only the retention not yet released stays committed.
     */
    public static BigDecimal desiredCommitment(String status, BigDecimal amount, BigDecimal billedNet, BigDecimal retentionAvailable) {
        if ("COMPLETE".equals(status)) return money(money(retentionAvailable).max(BigDecimal.ZERO));
        return desiredCommitment(status, amount, billedNet);
    }

    /** Null when the order can be marked complete: it is issued and has no claim still open. */
    public static String completeProblem(String status, boolean hasOpenClaim) {
        if (!"ISSUED".equals(status)) return "Only an issued order can be marked complete";
        if (hasOpenClaim) return "A claim on this order is not billed yet: bill or cancel it first";
        return null;
    }

    public static BigDecimal delta(BigDecimal committed, BigDecimal desired) {
        return money(desired).subtract(money(committed));
    }

    public static boolean editable(String status) { return "DRAFT".equals(status); }

    /**
     * Null when the order may be issued (awarded); otherwise why not. A non-compliant supplier blocks issue unless
     * a manager gave a reason to override.
     */
    public static String issueProblem(String status, int lineCount, BigDecimal amount, boolean hasBudgetLine,
                                      boolean supplierActive, boolean blockedByCompliance, String overrideReason) {
        if (!"DRAFT".equals(status)) return "Only a draft order can be issued";
        if (lineCount == 0 || money(amount).signum() <= 0) return "Add at least one line with an amount";
        if (!hasBudgetLine) return "Choose the budget line this package is paid from";
        if (!supplierActive) return "The supplier is not active";
        if (blockedByCompliance && (overrideReason == null || overrideReason.isBlank()))
            return "The supplier's required documents are missing or expired. A reason is needed to issue anyway";
        return null;
    }

    public static String retentionProblem(BigDecimal pct) {
        if (pct == null) return null;
        if (pct.signum() < 0 || pct.compareTo(new BigDecimal("100")) > 0) return "Retention must be between 0 and 100 %";
        return null;
    }

    /** Null when the order can be cancelled; claims (pack 2) will make this stricter. */
    public static String cancelProblem(String status) {
        if ("CANCELLED".equals(status)) return "The order is already cancelled";
        if ("COMPLETE".equals(status)) return "A completed order cannot be cancelled";
        return null;
    }
}
