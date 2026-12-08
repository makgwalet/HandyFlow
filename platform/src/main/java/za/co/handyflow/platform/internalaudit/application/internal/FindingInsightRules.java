package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Root-cause categories, repeat-finding suggestions and severity guidance (V1137). Pure logic, no database.
 * <ul>
 *   <li>Suggestions rank earlier findings by how many meaningful words their titles share, with a small boost when they are about the same audit area.
 *       They are suggestions only: a person confirms a repeat.</li>
 *   <li>A finding cannot repeat itself or a finding raised after it.</li>
 * </ul>
 */
public final class FindingInsightRules {
    private FindingInsightRules() {}

    public static final String INVALID_CODE = "INVALID_FINDING_INSIGHT";
    public static final double MIN_SCORE = 0.34, SAME_AREA_BOOST = 0.15;
    public static final int MAX_SUGGESTIONS = 5;

    public static final Map<String, String> CATEGORIES = new LinkedHashMap<>();
    static {
        CATEGORIES.put("PEOPLE", "People: skills, training, capacity or conduct");
        CATEGORIES.put("PROCESS", "Process: missing, unclear or not followed");
        CATEGORIES.put("SYSTEM", "System: application, configuration or access");
        CATEGORIES.put("POLICY", "Policy: missing, outdated or unclear");
        CATEGORIES.put("GOVERNANCE", "Governance: oversight, ownership or reporting");
        CATEGORIES.put("EXTERNAL", "External: supplier, regulator or event outside the company");
        CATEGORIES.put("OTHER", "Other");
    }

    /** What each severity level is meant to cover, so levels are chosen the same way each time. */
    public static final Map<String, String> SEVERITY_GUIDE = new LinkedHashMap<>();
    static {
        SEVERITY_GUIDE.put("CRITICAL", "A failure that has caused, or could readily cause, a material misstatement, a legal or regulatory breach, fraud or loss of key assets. Needs the Head of Internal Audit and management at once.");
        SEVERITY_GUIDE.put("HIGH", "A significant control weakness that exposes the company to a loss or breach that is likely without action. Fix within weeks.");
        SEVERITY_GUIDE.put("MEDIUM", "A control weakness with a real but limited impact, or a significant weakness that other controls partly cover. Fix within the quarter.");
        SEVERITY_GUIDE.put("LOW", "A minor weakness or an improvement opportunity with little direct risk. Fix when convenient.");
    }

    public static String categoryProblem(String category) {
        return category == null || category.isBlank() || CATEGORIES.containsKey(category) ? null : "Choose one of: " + String.join(", ", CATEGORIES.keySet()) + ".";
    }

    /** Null when the link is allowed. {@code earlierThanFinding} says whether the finding it repeats was raised before it. */
    public static String repeatProblem(UUID findingId, UUID repeatOf, boolean earlierThanFinding) {
        if (repeatOf == null) return null;
        if (repeatOf.equals(findingId)) return "A finding cannot repeat itself.";
        if (!earlierThanFinding) return "A finding can only repeat one raised before it.";
        return null;
    }

    private static final Set<String> STOP = Set.of("the", "and", "for", "not", "are", "was", "with", "from", "that", "this", "has", "have", "had", "been", "were",
            "lack", "lacks", "missing", "no", "of", "in", "on", "to", "a", "an", "is", "by", "or", "at", "as", "its", "their", "per", "without", "poor", "inadequate");

    static Set<String> words(String s) {
        Set<String> out = new java.util.LinkedHashSet<>();
        if (s == null) return out;
        for (String w : s.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (w.length() < 3 || STOP.contains(w)) continue;
            out.add(w.endsWith("s") && w.length() > 4 ? w.substring(0, w.length() - 1) : w);
        }
        return out;
    }

    /** Shared words over all distinct words, 0 to 1. */
    public static double similarity(String a, String b) {
        Set<String> x = words(a), y = words(b);
        if (x.isEmpty() || y.isEmpty()) return 0;
        long shared = x.stream().filter(y::contains).count();
        return (double) shared / (x.size() + y.size() - shared);
    }

    public record Candidate(UUID id, String title, String engagementName, String status, boolean sameArea) {}
    public record Suggestion(UUID id, String title, String engagementName, String status, boolean sameArea, double score) {}

    public static List<Suggestion> suggest(String title, List<Candidate> earlier) {
        List<Suggestion> out = new ArrayList<>();
        for (Candidate c : earlier) {
            double s = similarity(title, c.title());
            if (s <= 0) continue;
            double score = s + (c.sameArea() ? SAME_AREA_BOOST : 0);
            if (score >= MIN_SCORE) out.add(new Suggestion(c.id(), c.title(), c.engagementName(), c.status(), c.sameArea(), Math.round(score * 100) / 100.0));
        }
        out.sort(Comparator.comparingDouble(Suggestion::score).reversed().thenComparing(Suggestion::title));
        return out.size() > MAX_SUGGESTIONS ? out.subList(0, MAX_SUGGESTIONS) : out;
    }
}
