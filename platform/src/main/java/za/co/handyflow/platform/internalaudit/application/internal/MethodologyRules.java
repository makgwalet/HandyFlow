package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Rules for the versioned methodology and an engagement's record against it (V1140). Pure logic. */
public final class MethodologyRules {
    private MethodologyRules() {}
    public static final String INVALID_CODE = "INVALID_METHODOLOGY";
    public static final String STATE_CODE = "METHODOLOGY_STATE";
    public static final Set<String> STAGES = Set.of("PLANNING", "FIELDWORK", "REPORTING", "CLOSURE");
    public static final Set<String> OUTCOMES = Set.of("DONE", "NOT_APPLICABLE", "DEVIATION");
    public static final int MIN_NOTE = 10, MAX_NOTE = 500;

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    public static String versionProblem(String label, String title, String summary) {
        if (blank(label) || label.trim().length() > 30) return "Give a version label of up to 30 characters, such as v2.1.";
        if (blank(title) || title.trim().length() > 200) return "Give a title of up to 200 characters.";
        if (summary != null && summary.length() > 1000) return "The summary can be up to 1000 characters.";
        return null;
    }

    public static String itemProblem(String reference, String title, String requirement, String standardReference, String stage) {
        if (blank(reference) || reference.trim().length() > 30) return "Give a reference of up to 30 characters, such as 3.1.";
        if (blank(title) || title.trim().length() > 200) return "Give a title of up to 200 characters.";
        if (requirement != null && requirement.length() > 1000) return "The requirement can be up to 1000 characters.";
        if (standardReference != null && standardReference.length() > 100) return "The standard reference can be up to 100 characters.";
        if (stage == null || !STAGES.contains(stage)) return "Choose a stage: " + String.join(", ", List.of("PLANNING", "FIELDWORK", "REPORTING", "CLOSURE")) + ".";
        return null;
    }

    /** Edits and requirement changes are only for drafts. */
    public static String editProblem(String versionStatus) {
        return "DRAFT".equals(versionStatus) ? null : "Only a draft version can be changed. Make a new version instead.";
    }

    public static String publishProblem(String versionStatus, int items) {
        if (!"DRAFT".equals(versionStatus)) return "Only a draft version can be published.";
        if (items == 0) return "Add at least one requirement before publishing.";
        return null;
    }

    /** Null when an engagement may be pinned to a version in this state, given whether it already has recorded checks. */
    public static String pinProblem(String versionStatus, boolean hasChecks) {
        if (!"PUBLISHED".equals(versionStatus)) return "Only the published version can be followed.";
        if (hasChecks) return "This engagement has already recorded results against its methodology version, so it cannot be moved to another.";
        return null;
    }

    public static final String CLOSE_CODE = "METHODOLOGY_INCOMPLETE";

    /** Null when the engagement may be closed. A deviation or a not-applicable outcome counts as recorded; only requirements with no outcome hold closing back. */
    public static String closeProblem(boolean gateOn, boolean pinned, int open) {
        if (!gateOn || !pinned || open <= 0) return null;
        return open + (open == 1 ? " methodology requirement has" : " methodology requirements have") + " no recorded outcome. Record each as done, not applicable or a deviation with a reason before closing.";
    }

    public static String checkProblem(String outcome, String note) {
        if (outcome == null || !OUTCOMES.contains(outcome)) return "Choose DONE, NOT_APPLICABLE or DEVIATION.";
        if ("DONE".equals(outcome)) return note != null && note.length() > MAX_NOTE ? "The note can be up to " + MAX_NOTE + " characters." : null;
        int n = note == null ? 0 : note.trim().length();
        return n < MIN_NOTE || n > MAX_NOTE ? "Give a reason of " + MIN_NOTE + " to " + MAX_NOTE + " characters for " + ("DEVIATION".equals(outcome) ? "a deviation" : "a requirement that does not apply") + "." : null;
    }

    public record Progress(int total, int done, int notApplicable, int deviations, int open, int percentRecorded) {}

    /** {@code outcomes} maps item id to outcome for the items that have one. */
    public static Progress progress(List<String> itemIds, Map<String, String> outcomes) {
        int d = 0, na = 0, dev = 0;
        for (String id : itemIds) {
            String o = outcomes.get(id);
            if ("DONE".equals(o)) d++; else if ("NOT_APPLICABLE".equals(o)) na++; else if ("DEVIATION".equals(o)) dev++;
        }
        int total = itemIds.size(), open = total - d - na - dev;
        return new Progress(total, d, na, dev, open, total == 0 ? 0 : Math.round((total - open) * 100f / total));
    }
}
