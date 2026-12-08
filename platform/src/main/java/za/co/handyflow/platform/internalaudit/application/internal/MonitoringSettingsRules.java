package za.co.handyflow.platform.internalaudit.application.internal;

import java.math.BigDecimal;
import java.util.*;

/** The company's settings for continuous monitoring (V1143). Pure logic. A null value means "use the built-in value". */
public final class MonitoringSettingsRules {
    private MonitoringSettingsRules() {}
    public static final String INVALID_CODE = "INVALID_MONITORING_SETTINGS";

    /** Every rule the scan can raise, with a plain description, in the order shown. */
    public static final Map<String, String> RULES = new LinkedHashMap<>();
    static {
        RULES.put("DUPLICATE_JOURNAL", "Two posted journals with the same date, amount and reference");
        RULES.put("DUPLICATE_BANK_PAYMENT", "Two bank payments of the same amount to the same payee close together");
        RULES.put("SAME_MAKER_AND_POSTER", "A manual journal created and posted by the same person");
        RULES.put("ROUND_MANUAL_JOURNAL", "A large round-number manual journal");
        RULES.put("WEEKEND_POSTING", "A manual journal posted at a weekend");
        RULES.put("BACKDATED_JOURNAL", "A journal posted long after its date");
        RULES.put("MISSING_EXPLANATION", "A large manual journal with no description");
        RULES.put("SOD_CONFLICT", "A person who holds two permissions that should be separate");
    }

    public record Settings(BigDecimal threshold, Integer backdatedDays, Integer duplicateWindowDays, Integer lookbackDays, Set<String> disabledRules) {
        public static Settings none() { return new Settings(null, null, null, null, Set.of()); }
    }

    /** Null when the settings are allowed. */
    public static String problem(Settings s) {
        if (s.threshold() != null && (s.threshold().signum() <= 0 || s.threshold().compareTo(new BigDecimal("1000000000")) > 0)) return "The amount threshold must be above 0 and at most 1,000,000,000.";
        if (s.backdatedDays() != null && (s.backdatedDays() < 1 || s.backdatedDays() > 365)) return "Backdated days must be 1 to 365.";
        if (s.duplicateWindowDays() != null && (s.duplicateWindowDays() < 0 || s.duplicateWindowDays() > 30)) return "The duplicate window must be 0 to 30 days.";
        if (s.lookbackDays() != null && (s.lookbackDays() < 1 || s.lookbackDays() > 400)) return "The look-back must be 1 to 400 days.";
        for (String r : s.disabledRules()) if (!RULES.containsKey(r)) return "Unknown rule " + r + ".";
        return null;
    }

    /** What a scan uses: the value in the request, else the saved value, else the built-in one. */
    public static <T> T pick(T requested, T saved, T builtIn) { return requested != null ? requested : saved != null ? saved : builtIn; }

    public static List<MonitoringRules.Candidate> withoutDisabled(List<MonitoringRules.Candidate> found, Set<String> disabled) {
        if (disabled.isEmpty()) return found;
        return found.stream().filter(c -> !disabled.contains(c.rule())).toList();
    }

    public static String join(Set<String> rules) { return String.join(",", new TreeSet<>(rules)); }
    public static Set<String> split(String s) {
        Set<String> out = new TreeSet<>();
        if (s != null) for (String x : s.split(",")) if (!x.isBlank()) out.add(x.trim());
        return out;
    }
}
