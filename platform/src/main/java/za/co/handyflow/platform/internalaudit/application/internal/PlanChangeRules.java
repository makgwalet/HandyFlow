package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Rules for changing an annual audit plan. Pure logic, no database.
 * A draft plan can be edited freely (changes are still recorded). Once approved, any change needs a reason, a closed plan
 * cannot change, and entries can no longer be removed: they are marked deferred with a reason instead, so the plan keeps its history.
 */
public final class PlanChangeRules {
    private PlanChangeRules() {}

    public static final String REASON_CODE = "REASON_REQUIRED", CLOSED_CODE = "PLAN_CLOSED", REMOVE_CODE = "PLAN_APPROVED";
    public static final int MIN_REASON = 10, MAX_REASON = 300;
    public static final Set<String> ENTRY_STATUSES = Set.of("PLANNED", "IN_PROGRESS", "COMPLETED", "DEFERRED");

    /** A problem with changing a plan in this status at all, or null. */
    public static String lockProblem(String planStatus) {
        return "CLOSED".equals(planStatus) ? "This plan is closed and can no longer be changed." : null;
    }

    /** Draft plans need no reason. Any other plan needs one of 10 to 300 characters. */
    public static String reasonProblem(String planStatus, String reason) {
        if ("DRAFT".equals(planStatus)) return null;
        String clean = reason == null ? "" : reason.trim();
        if (clean.isEmpty()) return "This plan is already approved. Give a reason for the change.";
        if (clean.length() < MIN_REASON || clean.length() > MAX_REASON) return "The reason must be " + MIN_REASON + " to " + MAX_REASON + " characters.";
        return null;
    }

    public static String removeProblem(String planStatus) {
        return "DRAFT".equals(planStatus) ? null : "Entries cannot be removed from an approved plan. Mark the entry Deferred and give the reason.";
    }

    public static String statusProblem(String status) {
        return status == null || ENTRY_STATUSES.contains(status) ? null : "Status must be one of " + String.join(", ", new TreeSet<>(ENTRY_STATUSES)) + ".";
    }

    public static String quarterProblem(Integer quarter) {
        return quarter == null || (quarter >= 1 && quarter <= 4) ? null : "Planned quarter must be 1 to 4.";
    }

    /** Names of the fields whose values differ, in the order they appear in {@code order}. */
    public static List<String> changedFields(Map<String, ?> before, Map<String, ?> after, List<String> order) {
        List<String> out = new ArrayList<>();
        for (String f : order) if (!Objects.equals(before.get(f), after.get(f))) out.add(f);
        return out;
    }

    /** "quarter: 2 → 3; status: PLANNED → DEFERRED". Blank values read as "none". */
    public static String summary(Map<String, ?> before, Map<String, ?> after, List<String> order) {
        List<String> parts = new ArrayList<>();
        for (String f : changedFields(before, after, order))
            parts.add(f + ": " + show(before.get(f)) + " → " + show(after.get(f)));
        return String.join("; ", parts);
    }

    private static String show(Object v) {
        return v == null || v.toString().isBlank() ? "none" : v.toString();
    }
}
