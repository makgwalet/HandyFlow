package za.co.handyflow.platform.accountant.application.internal;

import java.time.LocalDate;
import java.util.*;

/**
 * Pure rules for versioned client-risk rule sets and their approval. Nothing here decides what the weights are, who the
 * compliance officer is, or which countries are high risk: those are the practice's to set and to approve.
 */
public final class RiskRuleRules {
    private RiskRuleRules() {}

    public static final String PENDING = "RISK_RULES_PENDING_APPROVAL", APPROVED = "APPROVED";
    public static final int MAX_POINTS = 10;

    public record Set_(UUID id, int version, String status, LocalDate effectiveFrom) {}

    /** Parses "ZA, gb ,US" into {ZA, GB, US}; null when any entry is not a two-letter code. */
    public static Set<String> parseCountries(String csv) {
        Set<String> out = new TreeSet<>();
        if (csv == null || csv.isBlank()) return out;
        for (String c : csv.split(",")) {
            String t = c.trim().toUpperCase();
            if (!t.matches("[A-Z]{2}")) return null;
            out.add(t);
        }
        return out;
    }

    public static String countriesText(Set<String> countries) { return String.join(",", new TreeSet<>(countries)); }

    public static String proposeProblem(LocalDate effectiveFrom, String summary, Map<String, Integer> points, Integer mediumFrom, Integer highFrom, String countriesCsv) {
        if (effectiveFrom == null) return "Say the date these rules take effect from.";
        if (summary == null || summary.isBlank()) return "Add a short summary of what changed.";
        if (summary.length() > 300) return "Keep the summary under 300 characters.";
        if (points == null) return "Give the points for each factor.";
        for (String k : ClientRiskRules.KEYS) {
            Integer v = points.get(k);
            if (v == null) return "Give the points for every factor (missing: " + k + ").";
            if (v < 0 || v > MAX_POINTS) return "Points must be between 0 and " + MAX_POINTS + " (" + k + ").";
        }
        for (String k : points.keySet()) if (!ClientRiskRules.KEYS.contains(k)) return "Unknown factor: " + k + ".";
        if (mediumFrom == null || highFrom == null) return "Give the score where Medium and High start.";
        if (mediumFrom < 1) return "Medium must start at 1 point or more.";
        if (highFrom <= mediumFrom) return "High must start above where Medium starts.";
        if (parseCountries(countriesCsv) == null) return "The country list must be two-letter codes separated by commas, for example IR,KP.";
        if (countriesCsv != null && countriesCsv.length() > 600) return "The country list is too long.";
        if (points.get("HIGH_RISK_COUNTRY") > 0 && parseCountries(countriesCsv).isEmpty())
            return "Points are given for a high-risk country but no countries are listed.";
        return null;
    }

    /**
     * Approval needs a named compliance officer (and, if the officer is a user, that user), a second person, and the date.
     * The proposer cannot approve. officerName / officerUser come from the saved settings.
     */
    public static String approvalProblem(String status, String officerName, UUID officerUser, UUID proposer, UUID approver, LocalDate approvedOn, LocalDate today) {
        if (!"SUBMITTED".equals(status)) return "Only a submitted rule set can be approved.";
        if (officerName == null || officerName.isBlank()) return "No compliance officer is named yet. Name the compliance officer before approving risk rules.";
        if (approver == null) return "Your user could not be identified.";
        if (officerUser != null && !officerUser.equals(approver)) return "Only the named compliance officer can approve risk rules.";
        if (approver.equals(proposer)) return "A different person must approve: whoever proposed the rules cannot approve them.";
        if (approvedOn == null) return "Give the date the rules were approved.";
        if (today != null && approvedOn.isAfter(today)) return "The approval date cannot be in the future.";
        return null;
    }

    public static String officerProblem(String name, String appointmentRef) {
        if (name == null || name.isBlank()) return "Give the compliance officer's name.";
        if (name.length() > 150) return "The name is too long (150 characters at most).";
        if (appointmentRef != null && appointmentRef.length() > 200) return "The appointment reference is too long (200 characters at most).";
        return null;
    }

    /** The approved set in force on a date: latest effective date on or before it, then highest version. */
    public static Set_ activeOn(List<Set_> sets, LocalDate date) {
        return sets.stream().filter(s -> APPROVED.equals(s.status()) && !s.effectiveFrom().isAfter(date))
                .max(Comparator.comparing(Set_::effectiveFrom).thenComparingInt(Set_::version)).orElse(null);
    }

    public static String state(List<Set_> sets, LocalDate today) { return activeOn(sets, today) == null ? PENDING : APPROVED; }

    /** True when a recorded assessment used something other than the rules now in force, so a person may want to record a new one. */
    public static boolean outOfDate(Integer recordedVersion, boolean recordedApproved, Integer versionNow) {
        if (versionNow == null) return recordedVersion != null;      // approved rules are no longer in force, or never were
        return recordedVersion == null || !recordedVersion.equals(versionNow) || !recordedApproved;
    }
}
