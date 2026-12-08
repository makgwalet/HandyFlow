package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.Set;

/** Pure checks for the risk register and control library. */
public final class RiskRegisterRules {
    private RiskRegisterRules() {}

    public static final Set<String> RISK_CATEGORIES = Set.of("STRATEGIC", "OPERATIONAL", "FINANCIAL", "COMPLIANCE", "TECHNOLOGY", "FRAUD", "REPUTATIONAL", "OTHER");
    public static final Set<String> RISK_STATUSES = Set.of("OPEN", "ACCEPTED", "CLOSED");
    public static final Set<String> CONTROL_TYPES = Set.of("PREVENTIVE", "DETECTIVE", "CORRECTIVE");
    public static final Set<String> CONTROL_NATURES = Set.of("MANUAL", "AUTOMATED", "HYBRID");
    public static final Set<String> CONTROL_FREQUENCIES = Set.of("CONTINUOUS", "DAILY", "WEEKLY", "MONTHLY", "QUARTERLY", "ANNUALLY", "AD_HOC");
    public static final Set<String> CONTROL_STATUSES = Set.of("ACTIVE", "RETIRED");
    public static final Set<String> COVERAGES = Set.of("FULL", "PARTIAL");

    /** A risk with this inherent score or higher and no active control is reported as unmitigated. */
    public static final int UNMITIGATED_FROM_SCORE = 10;

    public static String scaleProblem(String what, Integer value) {
        return value == null || value < 1 || value > 5 ? what + " must be a whole number from 1 to 5." : null;
    }

    public static int score(int likelihood, int impact) { return likelihood * impact; }

    /** 1-4 LOW, 5-9 MEDIUM, 10-16 HIGH, 17-25 CRITICAL. */
    public static String rating(int score) {
        if (score >= 17) return "CRITICAL";
        if (score >= 10) return "HIGH";
        if (score >= 5) return "MEDIUM";
        return "LOW";
    }

    /** Returns a problem for a risk's scores, or null. Residual is both-or-neither and may not exceed inherent. */
    public static String riskScoreProblem(Integer likelihood, Integer impact, Integer residualLikelihood, Integer residualImpact) {
        String p = scaleProblem("Likelihood", likelihood);
        if (p == null) p = scaleProblem("Impact", impact);
        if (p != null) return p;
        if (residualLikelihood == null && residualImpact == null) return null;
        if (residualLikelihood == null || residualImpact == null) return "Give both residual likelihood and residual impact, or neither.";
        p = scaleProblem("Residual likelihood", residualLikelihood);
        if (p == null) p = scaleProblem("Residual impact", residualImpact);
        if (p != null) return p;
        if (score(residualLikelihood, residualImpact) > score(likelihood, impact)) return "Residual risk cannot be higher than inherent risk.";
        return null;
    }

    public static String choiceProblem(String what, Set<String> allowed, String value) {
        return value == null || allowed.contains(value) ? null : what + " must be one of " + String.join(", ", new java.util.TreeSet<>(allowed)) + ".";
    }

    public static boolean unmitigated(int inherentScore, String riskStatus, int activeControlCount) {
        return "OPEN".equals(riskStatus) && inherentScore >= UNMITIGATED_FROM_SCORE && activeControlCount == 0;
    }

    /**
     * An open risk rated high or critical has active controls, but none of them has been shown to work (the latest test of each is
     * missing or INEFFECTIVE). Different from unmitigated, which means no active control at all.
     */
    public static boolean controlsUnproven(int inherentScore, String riskStatus, int activeControlCount, int provenControlCount) {
        return "OPEN".equals(riskStatus) && inherentScore >= UNMITIGATED_FROM_SCORE && activeControlCount > 0 && provenControlCount == 0;
    }
}
