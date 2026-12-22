package za.co.handyflow.platform.hr.domain.model;

import java.util.UUID;

/** Cost centres and pay groups (audit 3.13). Pure. */
public final class CostingRules {

    private CostingRules() {}

    public static final int MAX_CODE = 20, MAX_NAME = 100;

    /** Why a cost centre code cannot be used, or null. Letters, digits, dash, underscore and dot only. */
    public static String codeProblem(String code) {
        if (code == null || code.isBlank()) return "Give the cost centre a code.";
        String c = code.trim();
        if (c.length() > MAX_CODE) return "A cost centre code is at most " + MAX_CODE + " characters.";
        if (!c.matches("[A-Za-z0-9._-]+")) return "A cost centre code may hold letters, digits, dash, underscore and dot only.";
        return null;
    }

    public static String normaliseCode(String code) { return code == null ? null : code.trim().toUpperCase(java.util.Locale.ROOT); }

    public static String nameProblem(String name) {
        if (name == null || name.isBlank()) return "Give it a name.";
        return name.trim().length() > MAX_NAME ? "The name is too long (" + MAX_NAME + " characters at most)." : null;
    }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason for the change, so it can be explained later." : null;
    }

    /**
     * Whether a pay run limited to {@code newGroup} (null = everyone) would pay people another run already covers for the same days.
     * A run for everyone clashes with any run; a run for one group clashes with a run for everyone or for the same group.
     */
    public static boolean scopesClash(UUID existingGroup, UUID newGroup) {
        return existingGroup == null || newGroup == null || existingGroup.equals(newGroup);
    }
}
