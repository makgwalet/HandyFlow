package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.Set;
import java.util.TreeSet;

/** Rules for management's response to a finding. Pure logic, no database. */
public final class ManagementResponseRules {
    private ManagementResponseRules() {}

    public static final Set<String> POSITIONS = Set.of("ACCEPTED", "PARTLY_ACCEPTED", "DISAGREED");
    public static final int MIN_TEXT = 10, MIN_TEXT_WHEN_NOT_ACCEPTED = 20, MAX_TEXT = 2000;
    public static final String CLOSED_CODE = "FINDING_CLOSED", INVALID_CODE = "INVALID_RESPONSE";

    /**
     * Problem with a response, or null. A position is optional so that callers written before positions existed keep working;
     * the screen always sends one. Partly accepting or disagreeing must say why, so those need a longer text.
     */
    public static String problem(String position, String text) {
        if (position != null && !POSITIONS.contains(position))
            return "Position must be one of " + String.join(", ", new TreeSet<>(POSITIONS)) + ".";
        String clean = text == null ? "" : text.trim();
        int min = position == null || "ACCEPTED".equals(position) ? MIN_TEXT : MIN_TEXT_WHEN_NOT_ACCEPTED;
        if (clean.length() < min)
            return min == MIN_TEXT ? "Write the response (at least " + MIN_TEXT + " characters)."
                    : "Say why management does not fully accept the finding (at least " + MIN_TEXT_WHEN_NOT_ACCEPTED + " characters).";
        if (clean.length() > MAX_TEXT) return "The response must be at most " + MAX_TEXT + " characters.";
        return null;
    }

    /** A closed finding is a finished record: reopen it before responding again. */
    public static String findingProblem(String findingStatus) {
        return "CLOSED".equals(findingStatus) ? "This finding is closed. Reopen it before recording a response." : null;
    }

    public static String label(String position) {
        if (position == null) return "No position recorded";
        return switch (position) {
            case "ACCEPTED" -> "Accepted";
            case "PARTLY_ACCEPTED" -> "Partly accepted";
            case "DISAGREED" -> "Disagreed";
            default -> position;
        };
    }
}
