package za.co.handyflow.platform.projects.application.internal;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** A company's project rules: its own choice where it made one, the server default where it did not. Pure. */
public final class ProjectRuleSettingsRules {
    private ProjectRuleSettingsRules() {}

    public record Values(boolean requireApprovalGate, boolean allowSelfApprovalProjects, boolean allowSelfApprovalChanges,
                         boolean allowSelfApprovalDocuments, String workingDays,
                         java.math.BigDecimal defaultMarkupPct) {}

    /** Null means "not chosen". */
    public record Overrides(Boolean requireApprovalGate, Boolean allowSelfApprovalProjects, Boolean allowSelfApprovalChanges,
                            Boolean allowSelfApprovalDocuments, String workingDays,
                            java.math.BigDecimal defaultMarkupPct) {
        public static final Overrides NONE = new Overrides(null, null, null, null, null, null);
    }

    public static Values resolve(Overrides o, Values defaults) {
        if (o == null) return defaults;
        return new Values(
                o.requireApprovalGate() != null ? o.requireApprovalGate() : defaults.requireApprovalGate(),
                o.allowSelfApprovalProjects() != null ? o.allowSelfApprovalProjects() : defaults.allowSelfApprovalProjects(),
                o.allowSelfApprovalChanges() != null ? o.allowSelfApprovalChanges() : defaults.allowSelfApprovalChanges(),
                o.allowSelfApprovalDocuments() != null ? o.allowSelfApprovalDocuments() : defaults.allowSelfApprovalDocuments(),
                o.workingDays() != null && !o.workingDays().isBlank() ? o.workingDays() : defaults.workingDays(),
                o.defaultMarkupPct() != null ? o.defaultMarkupPct() : defaults.defaultMarkupPct());
    }

    /** 0 to 500 per cent, two decimals; empty means 0. */
    public static java.math.BigDecimal checkMarkup(java.math.BigDecimal pct) {
        if (pct == null) return java.math.BigDecimal.ZERO.setScale(2);
        if (pct.signum() < 0 || pct.compareTo(java.math.BigDecimal.valueOf(500)) > 0)
            throw new IllegalArgumentException("Markup must be between 0 and 500 per cent");
        return pct.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /**
     * "mon, tue,Wednesday" becomes "MON,TUE,WED" in week order. At least one day, and every word must be a day of the week;
     * anything else is refused instead of quietly turning into Monday to Friday.
     */
    public static String normaliseWorkingDays(String csv) {
        if (csv == null || csv.isBlank()) throw new IllegalArgumentException("Choose at least one working day");
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (String raw : csv.split(",")) {
            String t = raw.trim().toUpperCase();
            if (t.isEmpty()) continue;
            DayOfWeek found = null;
            if (t.length() >= 3) for (DayOfWeek d : DayOfWeek.values()) if (d.name().startsWith(t)) found = d;
            if (found == null) throw new IllegalArgumentException("'" + raw.trim() + "' is not a day of the week");
            days.add(found);
        }
        if (days.isEmpty()) throw new IllegalArgumentException("Choose at least one working day");
        return days.stream().map(d -> d.name().substring(0, 3)).collect(Collectors.joining(","));
    }
}
