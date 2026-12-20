package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Set;

/** Who may approve a maintenance quote, when a bill is too far over the quote, and which steps follow which (PR-25). Pure rules. */
public final class MaintenanceJobRules {
    private MaintenanceJobRules() {}

    /** Allowed next steps. A cancelled or completed job does not move. */
    private static final Map<String, Set<String>> NEXT = Map.of(
            "QUOTING", Set.of("QUOTED", "CANCELLED"),
            "QUOTED", Set.of("QUOTED", "APPROVED", "CANCELLED"),
            "APPROVED", Set.of("COMPLETED", "CANCELLED"),
            "COMPLETED", Set.of(),
            "CANCELLED", Set.of());

    public static boolean canMove(String from, String to) { return NEXT.getOrDefault(from, Set.of()).contains(to); }

    /** A quote is within the owner's limit only when a limit is set and the total (with VAT) is not more than it. */
    public static boolean withinLimit(BigDecimal totalInclVat, BigDecimal ownerLimit) {
        return ownerLimit != null && totalInclVat != null && totalInclVat.compareTo(ownerLimit) <= 0;
    }

    /**
     * Who may approve: within the limit, anyone who manages maintenance; above it (or with no limit set), only an approver,
     * and never the person who appointed the contractor. {@code appointer} and {@code approver} are user ids as text; null means unknown.
     * Returns null when allowed, or the reason it is not.
     */
    public static String approvalProblem(BigDecimal totalInclVat, BigDecimal ownerLimit, boolean isApprover, String appointer, String approver) {
        if (withinLimit(totalInclVat, ownerLimit)) return null;
        if (!isApprover) return ownerLimit == null
                ? "No spending limit is set for this owner, so an approver must approve this job."
                : "This quote is more than the owner's limit of R" + ownerLimit.toPlainString() + ", so an approver must approve it.";
        if (appointer != null && appointer.equals(approver)) return "Someone other than the person who appointed the contractor must approve this quote.";
        return null;
    }

    /** The final bill may be up to 10% (and not more than R500) over the approved quote without another approval. */
    public static boolean overrunNeedsApproval(BigDecimal approvedTotal, BigDecimal finalTotal) {
        if (approvedTotal == null || finalTotal == null) return false;
        BigDecimal extra = finalTotal.subtract(approvedTotal);
        if (extra.signum() <= 0) return false;
        BigDecimal allowed = approvedTotal.multiply(new BigDecimal("0.10")).setScale(2, RoundingMode.HALF_UP).min(new BigDecimal("500.00"));
        return extra.compareTo(allowed) > 0;
    }

    public static String rechargeProblem(String to, boolean hasOwner, boolean alreadyRecharged, String status) {
        if (!"COMPLETED".equals(status)) return "Only a finished job can be recharged.";
        if (alreadyRecharged) return "This job has already been recharged.";
        if (!"OWNER".equals(to) && !"TENANT".equals(to)) return "Choose the owner or the tenant.";
        if ("OWNER".equals(to) && !hasOwner) return "This property has no owner on file. Add the owner first.";
        return null;
    }
}
