package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Set;

/** Rules for materiality and risk assessment of an engagement. Pure, so tested without Spring or a database. The firm chooses its own percentages and rating scheme; nothing here is a standards claim. */
public final class PlanningRules {

    private PlanningRules() {}

    public static final Set<String> BENCHMARKS = Set.of("REVENUE", "PROFIT_BEFORE_TAX", "TOTAL_ASSETS", "EQUITY", "TOTAL_EXPENSES", "OTHER");
    public static final Set<String> LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    public static final Set<String> ASSERTIONS = Set.copyOf(MethodologyRules.ASSERTIONS);
    /** Engagement statuses in which planning records may be changed. */
    private static final Set<String> OPEN = Set.of("PLANNING", "FIELDWORK", "REVIEW");

    public record Computed(BigDecimal overall, BigDecimal performance, BigDecimal trivial) {}

    public static String editableProblem(String engagementStatus) {
        return OPEN.contains(engagementStatus) ? null : "Planning records can be changed only while the engagement is in planning, fieldwork or review";
    }

    private static boolean pct(BigDecimal p) { return p != null && p.signum() > 0 && p.compareTo(BigDecimal.valueOf(100)) <= 0; }

    public static String materialityProblem(String benchmark, BigDecimal amount, BigDecimal benchPct, BigDecimal perfPct, BigDecimal trivialPct, String rationale) {
        if (benchmark == null || !BENCHMARKS.contains(benchmark)) return "Choose the benchmark";
        if (amount == null || amount.signum() <= 0) return "The benchmark amount must be more than zero";
        if (!pct(benchPct)) return "The benchmark percentage must be above 0 and at most 100";
        if (!pct(perfPct)) return "The performance materiality percentage must be above 0 and at most 100";
        if (!pct(trivialPct)) return "The clearly trivial percentage must be above 0 and at most 100";
        if (rationale == null || rationale.isBlank()) return "Record why this benchmark and these percentages were chosen";
        if (rationale.length() > 5000) return "The rationale is too long (5 000 characters at most)";
        return null;
    }

    /** Overall = amount x benchmark %; performance = overall x performance %; trivial = overall x trivial %. Rounded to cents. */
    public static Computed compute(BigDecimal amount, BigDecimal benchPct, BigDecimal perfPct, BigDecimal trivialPct) {
        BigDecimal h = BigDecimal.valueOf(100);
        BigDecimal overall = amount.multiply(benchPct).divide(h, 2, RoundingMode.HALF_UP);
        return new Computed(overall, overall.multiply(perfPct).divide(h, 2, RoundingMode.HALF_UP), overall.multiply(trivialPct).divide(h, 2, RoundingMode.HALF_UP));
    }

    /** A different person with an approving role approves the version; approving twice is refused. */
    public static String materialityApprovalProblem(boolean alreadyApproved, Object setBy, Object approver, Collection<String> approverRoles) {
        if (alreadyApproved) return "This version is already approved";
        return EngagementRules.approverProblem(setBy, approver, approverRoles);
    }

    public static String suggested(String inherent, String control) {
        return rank(inherent) >= rank(control) ? inherent : control;
    }

    private static int rank(String l) { return "HIGH".equals(l) ? 3 : "MEDIUM".equals(l) ? 2 : 1; }

    public static String riskProblem(String area, String assertion, String inherent, String control, String finalLevel, String overrideReason, String response) {
        if (area == null || area.isBlank()) return "Name the area or account at risk";
        if (area.length() > 200) return "The area name is too long (200 characters at most)";
        if (assertion != null && !assertion.isBlank() && !ASSERTIONS.contains(assertion)) return "Choose an assertion from the list";
        if (inherent == null || !LEVELS.contains(inherent)) return "Rate the inherent risk";
        if (control == null || !LEVELS.contains(control)) return "Rate the control risk";
        String s = suggested(inherent, control);
        String f = finalLevel == null || finalLevel.isBlank() ? s : finalLevel;
        if (!LEVELS.contains(f)) return "Choose the final risk rating";
        if (!f.equals(s) && (overrideReason == null || overrideReason.isBlank())) return "The final rating differs from the suggested one; record the reason";
        if (overrideReason != null && overrideReason.length() > 2000) return "The reason is too long (2 000 characters at most)";
        if (response != null && response.length() > 2000) return "The planned response is too long (2 000 characters at most)";
        return null;
    }

    /** The rating that applies: the final one, defaulting to the suggested one. */
    public static String effective(String inherent, String control, String finalLevel) {
        return finalLevel == null || finalLevel.isBlank() ? suggested(inherent, control) : finalLevel;
    }
}
