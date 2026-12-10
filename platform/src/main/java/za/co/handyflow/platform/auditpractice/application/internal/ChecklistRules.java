package za.co.handyflow.platform.auditpractice.application.internal;

import java.util.Set;

/** Rules for the firm-written going-concern and subsequent-events checklists. The system supplies no items and draws no conclusion. */
public final class ChecklistRules {
    private ChecklistRules() {}

    public static final Set<String> KINDS = Set.of("GOING_CONCERN", "SUBSEQUENT_EVENTS");

    public static String kindProblem(String kind) {
        return kind != null && KINDS.contains(kind) ? null : "Unknown list";
    }

    public static String textProblem(String text) {
        if (text == null || text.isBlank()) return "Write the item";
        if (text.length() > 2_000) return "The item is too long (2 000 characters at most)";
        return null;
    }

    public static String editProblem(String status) {
        return "OPEN".equals(status) ? null : "Reopen the item before changing it";
    }

    public static String resolveProblem(String current, String target, String note) {
        if (!"OPEN".equals(current)) return "That item is already resolved";
        if (!"DONE".equals(target) && !"NOT_NEEDED".equals(target)) return "Choose done or not needed";
        if (note == null || note.isBlank()) return "Record a note on what was done or why it is not needed";
        return null;
    }

    public static String reopenProblem(String current, String reason) {
        if ("OPEN".equals(current)) return "That item is already open";
        if (reason == null || reason.isBlank()) return "Say why it is being reopened";
        return null;
    }
}
