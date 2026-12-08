package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.*;

/** Pure rules for the multi-year audit strategy and the check of annual plans against it. */
public final class StrategyRules {
    private StrategyRules() {}

    public static final String CODE = "AUDIT_STRATEGY";
    public static final int MAX_YEARS = 5;
    public static final Set<String> HIGH = Set.of("HIGH", "CRITICAL");

    public static String detailsProblem(String name, int startYear, int endYear) {
        if (name == null || name.trim().length() < 3) return "Give the strategy a name of at least 3 characters.";
        if (name.trim().length() > 200) return "The name is too long (200 characters at most).";
        if (startYear < 2000 || endYear > 2200) return "Give years between 2000 and 2200.";
        if (endYear < startYear) return "The strategy cannot end before it starts.";
        return endYear - startYear + 1 > MAX_YEARS ? "A strategy covers at most " + MAX_YEARS + " years." : null;
    }

    public static String editProblem(String status) { return "APPROVED".equals(status) ? "An approved strategy cannot be changed. Write a new one." : null; }

    public static String coverageProblem(String status, int year, int startYear, int endYear, String rationale) {
        String p = editProblem(status);
        if (p != null) return p;
        if (year < startYear || year > endYear) return "That year is outside the strategy (" + startYear + " to " + endYear + ").";
        return rationale != null && rationale.trim().length() > 300 ? "The rationale is too long (300 characters at most)." : null;
    }

    public static String approveProblem(String status, int coverageCount) {
        if ("APPROVED".equals(status)) return "This strategy is already approved.";
        return coverageCount == 0 ? "Choose at least one area and year before approving." : null;
    }

    public record Area(UUID universeEntryId, String name, String risk, List<Integer> strategyYears, List<Integer> plannedYears, List<String> flags) {}
    public record Summary(int areas, int highRiskNotInStrategy, int missedYears) {}

    /**
     * One row per area. NOT_IN_STRATEGY: rated high or critical but in no year of the strategy. MISSED_YEAR: a strategy year already past
     * (before {@code currentYear}) with no annual plan entry for the area. Flags are things to look at, not verdicts.
     */
    public static Area analyse(UUID id, String name, String risk, Collection<Integer> strategyYears, Collection<Integer> planYears, int startYear, int endYear, int currentYear) {
        List<Integer> s = new ArrayList<>(new TreeSet<>(strategyYears));
        List<Integer> p = new ArrayList<>(new TreeSet<>(planYears));
        p.removeIf(y -> y < startYear || y > endYear);
        List<String> flags = new ArrayList<>();
        if (risk != null && HIGH.contains(risk) && s.isEmpty()) flags.add("NOT_IN_STRATEGY");
        if (s.stream().anyMatch(y -> y < currentYear && !p.contains(y))) flags.add("MISSED_YEAR");
        return new Area(id, name, risk, s, p, flags);
    }

    public static Summary summarise(List<Area> areas) {
        return new Summary(areas.size(), (int) areas.stream().filter(a -> a.flags().contains("NOT_IN_STRATEGY")).count(), (int) areas.stream().filter(a -> a.flags().contains("MISSED_YEAR")).count());
    }
}
