package za.co.handyflow.platform.tasks.domain.rules;

/**
 * The Tasks plan limit (owner decision, 23 Dec 2026). What is counted: the active users who are the assignee of at least one open task of the
 * company. Plan enforcement is OFF, MONITOR or ENFORCE; a company with no setting is OFF. Only ENFORCE refuses, and only the act of assigning a task
 * to a user who is not already counted, once the limit is reached. Reading, working and keeping what exists is never limited. No number is built in.
 * Pure.
 */
public final class TasksPlanLimitRules {
    private TasksPlanLimitRules() {}

    public enum Mode { OFF, MONITOR, ENFORCE }

    public static Mode parse(String s) {
        if (s == null || s.isBlank()) return Mode.OFF;
        try { return Mode.valueOf(s.trim().toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Enforcement must be OFF, MONITOR or ENFORCE."); }
    }

    /** NO_LIMIT, OK, NEAR (80 percent or more), AT_LIMIT or OVER. */
    public static String status(long used, Integer limit) {
        if (limit == null) return "NO_LIMIT";
        if (used > limit) return "OVER";
        if (used == limit) return "AT_LIMIT";
        return used >= limit * 0.8 ? "NEAR" : "OK";
    }

    /** Why a limit cannot be saved, or null. An empty limit means no limit. */
    public static String limitProblem(Integer limit) {
        return limit != null && limit < 1 ? "The limit must be at least 1, or left empty for no limit." : null;
    }

    /** The message for a refused assignment, or null when it is allowed. */
    public static String refusal(Mode mode, boolean alreadyCounted, long used, Integer limit) {
        if (mode != Mode.ENFORCE || limit == null || alreadyCounted || used < limit) return null;
        return "Your plan allows " + limit + " people with tasks and " + used
                + " already have tasks. Nothing you already have has been touched. Give the task to someone who already has tasks, or ask your administrator about a larger plan.";
    }
}
