package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Projects tier limits. Pure rules. Two things are counted: active projects and internal users (people who are members of a project that is not
 * closed or cancelled). Only taking a project to ACTIVE can be refused, and only when enforcement is ENFORCE. Internal users are counted and shown but never
 * refused, because refusing would stop someone being added to a job part-way through. Reading, working and keeping what exists is never limited.
 */
public final class ProjectsEntitlementRules {
    private ProjectsEntitlementRules() {}

    public enum Mode { OFF, MONITOR, ENFORCE }

    public static final String ACTIVE_PROJECTS = "ACTIVE_PROJECTS", INTERNAL_USERS = "INTERNAL_USERS";
    public static final List<String> KEYS = List.of(ACTIVE_PROJECTS, INTERNAL_USERS);
    public static final List<String> REFUSABLE = List.of(ACTIVE_PROJECTS);
    public static final Map<String, String> LABEL = Map.of(ACTIVE_PROJECTS, "active projects", INTERNAL_USERS, "internal users");

    /** NO_LIMIT, OK, NEAR (80 percent or more), AT_LIMIT (100 percent) or OVER (past it). */
    public static String status(long used, Integer limit) {
        if (limit == null) return "NO_LIMIT";
        if (used > limit) return "OVER";
        if (used == limit) return "AT_LIMIT";
        return used >= limit * 0.8 ? "NEAR" : "OK";
    }

    /** What the extras past the included allowance would cost for a month, excl. VAT. Zero when within it, unlimited, or no extra price is set. */
    public static BigDecimal extraCharge(long used, Integer included, BigDecimal unitPrice) {
        if (included == null || unitPrice == null || used <= included) return BigDecimal.ZERO;
        return unitPrice.multiply(BigDecimal.valueOf(used - included));
    }

    public static Mode parse(String s) {
        if (s == null) return Mode.OFF;
        try { return Mode.valueOf(s.trim().toUpperCase()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("Enforcement must be OFF, MONITOR or ENFORCE."); }
    }

    public static boolean wouldExceed(long used, long adding, Integer limit) {
        return limit != null && used + adding > limit;
    }

    /** The message for a refused activation, or null when allowed. Only ENFORCE refuses, and only for a refusable key. */
    public static String refusal(Mode mode, String key, long used, long adding, Integer limit, String tierName) {
        if (mode != Mode.ENFORCE || !REFUSABLE.contains(key) || !wouldExceed(used, adding, limit)) return null;
        return "Your " + tierName + " tier allows " + limit + " " + LABEL.get(key) + " and you have " + used
                + ". Nothing you already have has been touched. Complete or put a project on hold, or ask your administrator to move to a larger tier.";
    }

    /** Why a limit value cannot be saved, or null. A blank value means no limit. */
    public static String limitProblem(String key, Integer value, BigDecimal extraPrice) {
        if (!KEYS.contains(key)) return "The limit must be one of " + String.join(", ", KEYS) + ".";
        if (value != null && value < 1) return "A limit must be at least 1, or left empty for no limit.";
        if (extraPrice != null && extraPrice.signum() < 0) return "The price of an extra cannot be negative.";
        return null;
    }

    public static String tierCodeProblem(String code, String name) {
        if (code == null || !code.matches("[A-Z][A-Z0-9_]{1,29}")) return "The tier code must be 2 to 30 capital letters, digits or underscores, starting with a letter.";
        if (name == null || name.trim().isEmpty()) return "Give the tier a name.";
        return null;
    }
}
