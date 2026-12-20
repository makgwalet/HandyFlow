package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Set;

/** Rules for rental applications (PR-28): consent before any check, affordability, steps, and how long declined applications are kept. Pure. */
public final class ApplicationRules {
    private ApplicationRules() {}

    /** Rent as a share of income that most agents accept (30% by default). */
    public static final BigDecimal DEFAULT_MAX_RENT_SHARE = new BigDecimal("0.30");
    public static final int DECLINED_KEEP_DAYS = 180;

    private static final Map<String, Set<String>> NEXT = Map.of(
            "NEW", Set.of("SCREENING", "APPROVED", "DECLINED", "WITHDRAWN"),
            "SCREENING", Set.of("SCREENING", "APPROVED", "DECLINED", "WITHDRAWN"),
            "APPROVED", Set.of("CONVERTED", "DECLINED", "WITHDRAWN"),
            "DECLINED", Set.of(), "WITHDRAWN", Set.of(), "CONVERTED", Set.of());

    public static boolean canMove(String from, String to) { return NEXT.getOrDefault(from, Set.of()).contains(to); }

    /** A check may only be run when the applicant has agreed to it. Hard block. */
    public static String consentProblem(OffsetDateTime consentAt) {
        return consentAt == null ? "The applicant has not agreed to a credit and reference check. Get their consent first." : null;
    }

    /** PASS when rent is within the share of income, REVIEW when up to 10 points over, otherwise FAIL. No income means REVIEW. */
    public static String affordability(BigDecimal income, BigDecimal rent, BigDecimal maxShare) {
        if (income == null || income.signum() <= 0 || rent == null) return "REVIEW";
        BigDecimal share = rent.divide(income, 4, RoundingMode.HALF_UP);
        if (share.compareTo(maxShare) <= 0) return "PASS";
        return share.compareTo(maxShare.add(new BigDecimal("0.10"))) <= 0 ? "REVIEW" : "FAIL";
    }

    /** What stops an approval: any failed check, or no check at all. Null when approval may go ahead. A review outcome needs the note. */
    public static String approvalProblem(java.util.List<String> latestOutcomes, String note) {
        if (latestOutcomes.isEmpty()) return "Run at least one check (affordability or credit) before approving.";
        if (latestOutcomes.contains("FAIL")) return "A check failed. Decline the application, or write why you are going ahead and ask an approver.";
        if (latestOutcomes.contains("REVIEW") && (note == null || note.trim().length() < 5)) return "A check needs a second look. Write why you are approving.";
        return null;
    }

    public static boolean purgeable(String status, OffsetDateTime decidedAt, OffsetDateTime now) {
        return ("DECLINED".equals(status) || "WITHDRAWN".equals(status)) && decidedAt != null && decidedAt.plusDays(DECLINED_KEEP_DAYS).isBefore(now);
    }

    public static String maskId(String id) {
        if (id == null || id.length() < 4) return id == null ? null : "****";
        return "*".repeat(id.length() - 4) + id.substring(id.length() - 4);
    }
}
