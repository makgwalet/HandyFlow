package za.co.handyflow.platform.internalaudit.application.internal;

import java.time.LocalDate;
import java.util.*;

/** Pure rules for the combined assurance map. It records who says they give assurance; it does not judge them. */
public final class AssuranceRules {
    private AssuranceRules() {}

    public static final String CODE = "AUDIT_ASSURANCE";
    public static final int MAX_PER_AREA = 30;
    public static final List<String> LINES = List.of("FIRST", "SECOND", "THIRD", "EXTERNAL");

    public static String problem(String line, String provider, String activity, LocalDate lastDone, Integer everyMonths, LocalDate today, int alreadyOnArea) {
        if (line == null || !LINES.contains(line)) return "Choose the line: first, second, third or external.";
        if (provider == null || provider.trim().length() < 2 || provider.trim().length() > 200) return "Name who gives the assurance (2 to 200 characters).";
        if (activity == null || activity.trim().length() < 5 || activity.trim().length() > 300) return "Say what they do (5 to 300 characters).";
        if (lastDone != null && lastDone.isAfter(today)) return "The last time it was done cannot be in the future.";
        if (everyMonths != null && (everyMonths < 1 || everyMonths > 60)) return "How often must be 1 to 60 months.";
        return alreadyOnArea >= MAX_PER_AREA ? "An area can list up to " + MAX_PER_AREA + " providers." : null;
    }

    /** Overdue when a frequency is set and the next due date has passed. No date, or no frequency, is not overdue, but is shown as undated. */
    public static boolean overdue(LocalDate lastDone, Integer everyMonths, LocalDate today) {
        return lastDone != null && everyMonths != null && lastDone.plusMonths(everyMonths).isBefore(today);
    }

    public record Provider(UUID id, String line, String provider, String activity, LocalDate lastDone, Integer everyMonths, String note, boolean overdue, boolean undated) {}
    public record Area(UUID universeEntryId, String name, String risk, List<String> lines, List<Provider> providers, List<String> flags) {}
    public record Summary(int areas, int noAssurance, int firstLineOnly, int overdue, int highRiskWithoutIndependent) {}

    public static Provider provider(UUID id, String line, String provider, String activity, LocalDate lastDone, Integer every, String note, LocalDate today) {
        return new Provider(id, line, provider, activity, lastDone, every, note, overdue(lastDone, every, today), lastDone == null);
    }

    /**
     * NO_ASSURANCE: nobody listed. ONLY_FIRST_LINE: only management's own checks. OVERDUE: a listed activity is past its stated frequency.
     * HIGH_RISK_NO_INDEPENDENT: rated high or critical with no third line or external provider. Things to look at, not verdicts.
     */
    public static Area analyse(UUID id, String name, String risk, List<Provider> providers) {
        Set<String> lines = new TreeSet<>(Comparator.comparingInt(LINES::indexOf));
        providers.forEach(p -> lines.add(p.line()));
        List<String> flags = new ArrayList<>();
        if (providers.isEmpty()) flags.add("NO_ASSURANCE");
        else if (lines.equals(Set.of("FIRST"))) flags.add("ONLY_FIRST_LINE");
        if (providers.stream().anyMatch(Provider::overdue)) flags.add("OVERDUE");
        boolean independent = lines.contains("THIRD") || lines.contains("EXTERNAL");
        if (risk != null && StrategyRules.HIGH.contains(risk) && !independent) flags.add("HIGH_RISK_NO_INDEPENDENT");
        return new Area(id, name, risk, new ArrayList<>(lines), providers, flags);
    }

    public static Summary summarise(List<Area> areas) {
        return new Summary(areas.size(), count(areas, "NO_ASSURANCE"), count(areas, "ONLY_FIRST_LINE"), count(areas, "OVERDUE"), count(areas, "HIGH_RISK_NO_INDEPENDENT"));
    }
    private static int count(List<Area> areas, String flag) { return (int) areas.stream().filter(a -> a.flags().contains(flag)).count(); }
}
