package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.Set;

/**
 * Rules for the firm's register of security compromises. The firm, with its own advisers, decides whether and when to tell the Information
 * Regulator or the people affected; the register records what it did and never states that anything must or need not be reported.
 * Pure, so tested without Spring.
 */
public final class SecurityIncidentRules {
    private SecurityIncidentRules() {}

    public static final Set<String> KINDS = Set.of("UNAUTHORISED_ACCESS", "LOST_OR_STOLEN_DEVICE", "MALWARE", "DATA_LOSS", "MISDIRECTED_DISCLOSURE", "OTHER");
    public static final Set<String> PERSONAL_INFO = Set.of("YES", "NO", "UNKNOWN");

    public static String createProblem(String kind, String description, LocalDate discoveredOn, LocalDate occurredOn, String personalInfo, LocalDate today) {
        if (kind == null || !KINDS.contains(kind)) return "Choose what kind of incident it was";
        if (description == null || description.isBlank()) return "Describe what happened";
        if (description.length() > 5000) return "The description is too long (5 000 characters at most)";
        if (discoveredOn == null) return "Give the date it was discovered";
        if (discoveredOn.isAfter(today)) return "The date discovered cannot be in the future";
        if (occurredOn != null && occurredOn.isAfter(discoveredOn)) return "It cannot have happened after it was discovered";
        if (personalInfo == null || !PERSONAL_INFO.contains(personalInfo)) return "Say whether personal information was involved, or that it is not yet known";
        return null;
    }

    /** Personal information can be assessed once, from unknown to yes or no. */
    public static String assessProblem(String current, String chosen) {
        if (!"UNKNOWN".equals(current)) return "Whether personal information was involved has already been recorded";
        if (!"YES".equals(chosen) && !"NO".equals(chosen)) return "Choose yes or no";
        return null;
    }

    /** kind is "REGULATOR" or "SUBJECTS". The date can be recorded once. */
    public static String notifyProblem(String kind, String status, LocalDate already, LocalDate discoveredOn, LocalDate sentOn, LocalDate today) {
        if (!"REGULATOR".equals(kind) && !"SUBJECTS".equals(kind)) return "Choose the Information Regulator or the people affected";
        if (already != null) return "That notification is already recorded";
        if (sentOn == null) return "Give the date";
        if (sentOn.isAfter(today)) return "The date cannot be in the future";
        if (sentOn.isBefore(discoveredOn)) return "That cannot be earlier than the date the incident was discovered";
        return null;
    }

    public static String moveProblem(String from, String to, String note) {
        if (to == null || !(to.equals("CONTAINED") || to.equals("CLOSED"))) return "Choose contained or closed";
        if ("CLOSED".equals(from)) return "A closed incident cannot be changed";
        if (from.equals(to)) return "It is already " + to.toLowerCase();
        if ("CLOSED".equals(to) && (note == null || note.isBlank())) return "Say how it was dealt with before closing it";
        if (note != null && note.length() > 5000) return "The note is too long (5 000 characters at most)";
        return null;
    }

    /** A plain prompt, never a deadline or a legal conclusion. Null when nothing is outstanding. */
    public static String prompt(String status, String personalInfo, LocalDate regulatorNotifiedOn, LocalDate subjectsNotifiedOn) {
        if ("CLOSED".equals(status)) return null;
        if ("UNKNOWN".equals(personalInfo)) return "Whether personal information was involved is not yet recorded.";
        if ("YES".equals(personalInfo) && regulatorNotifiedOn == null && subjectsNotifiedOn == null)
            return "Personal information was involved and no notification is recorded. Decide with your adviser whether and when to notify.";
        return null;
    }
}
