package za.co.handyflow.platform.fleet.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Who may approve a quotation. The person who raised the work order may approve small jobs themselves (so a one-person fleet office still works),
 * but above the self-approval limit a different person must approve it. Pure so it is easy to test.
 */
public final class WorkOrderApprovalRules {
    private WorkOrderApprovalRules() {}

    /** Null when this person may approve; otherwise why not. */
    public static String problem(UUID requestedBy, UUID approver, BigDecimal quotedAmount, BigDecimal selfApprovalLimit) {
        if (approver == null || requestedBy == null || !requestedBy.equals(approver)) return null;
        BigDecimal amount = quotedAmount == null ? BigDecimal.ZERO : quotedAmount;
        BigDecimal limit = selfApprovalLimit == null ? BigDecimal.ZERO : selfApprovalLimit;
        if (amount.compareTo(limit) <= 0) return null;
        return "This quotation (R" + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
                + ") is above R" + limit.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
                + ", the most you may approve on a work order you raised yourself. Ask someone else to approve it.";
    }

    /**
     * Null while the actual cost is within the approved quotation plus the margin; otherwise why more cost cannot be added.
     * Both amounts are before VAT (the quotation is too). No quotation means nothing to hold the cost to.
     */
    public static String overrunProblem(BigDecimal quoted, BigDecimal actual, BigDecimal marginPercent) {
        if (quoted == null || quoted.signum() <= 0 || actual == null) return null;
        BigDecimal margin = marginPercent == null || marginPercent.signum() < 0 ? BigDecimal.ZERO : marginPercent;
        BigDecimal allowed = quoted.multiply(BigDecimal.ONE.add(margin.movePointLeft(2))).setScale(2, java.math.RoundingMode.HALF_UP);
        if (actual.compareTo(allowed) <= 0) return null;
        return "The costs on this work order (R" + actual.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
                + ") are above the approved quotation (R" + quoted.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
                + ") plus the " + margin.stripTrailingZeros().toPlainString() + "% margin (R" + allowed.toPlainString()
                + "). Revise the quotation and get it approved again before adding more cost.";
    }
}
