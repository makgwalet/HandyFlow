package za.co.handyflow.platform.desk.domain.model;

import java.util.Map;
import java.util.Set;

/** Impact x urgency to priority. A company may override any cell; missing cells use the default below. */
public final class DeskPriorityMatrix {

    public static final Set<String> LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    public static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH", "URGENT");

    private DeskPriorityMatrix() {}

    public static String key(String impact, String urgency) {
        return impact + "|" + urgency;
    }

    /** The built-in matrix (the usual 3x3 service-desk grid). */
    public static String defaultPriority(String impact, String urgency) {
        int score = rank(impact) + rank(urgency); // 2..6
        return switch (score) {
            case 6 -> "URGENT";
            case 5 -> "HIGH";
            case 4 -> "NORMAL";
            default -> "LOW";
        };
    }

    /** Priority for the cell, using the company's overrides first. */
    public static String resolve(String impact, String urgency, Map<String, String> overrides) {
        if (!LEVELS.contains(impact) || !LEVELS.contains(urgency)) {
            throw new IllegalArgumentException("Impact and urgency must be LOW, MEDIUM or HIGH");
        }
        String o = overrides == null ? null : overrides.get(key(impact, urgency));
        return o != null ? o : defaultPriority(impact, urgency);
    }

    private static int rank(String level) {
        return switch (level) {
            case "HIGH" -> 3;
            case "MEDIUM" -> 2;
            default -> 1;
        };
    }
}
