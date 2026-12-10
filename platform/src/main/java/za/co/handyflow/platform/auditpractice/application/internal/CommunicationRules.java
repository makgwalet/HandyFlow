package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.Set;

/**
 * Rules for communications to management and to those charged with governance, and the points raised in them.
 * The firm writes its own letters and chooses its own wording and severity; nothing here classifies a deficiency under any standard. Pure, so tested without Spring.
 */
public final class CommunicationRules {
    private CommunicationRules() {}

    public static final Set<String> KINDS = Set.of("MANAGEMENT_LETTER", "GOVERNANCE_COMMUNICATION");
    public static final Set<String> CATEGORIES = Set.of("CONTROL_DEFICIENCY", "AUDIT_MATTER", "OTHER");
    public static final Set<String> SEVERITIES = Set.of("HIGH", "MEDIUM", "LOW");
    private static final Set<String> ROLES = Set.of("PARTNER", "MANAGER");

    public static String createProblem(String kind, String title, String addressee) {
        if (kind == null || !KINDS.contains(kind)) return "Choose a management letter or a communication with those charged with governance";
        if (title == null || title.isBlank()) return "Give the communication a title";
        if (title.trim().length() > 200) return "The title can be at most 200 characters";
        if (addressee == null || addressee.isBlank()) return "Say who it is addressed to";
        if (addressee.trim().length() > 200) return "The addressee can be at most 200 characters";
        return null;
    }

    public static String draftProblem(String status) {
        return "DRAFT".equals(status) ? null : "An issued communication cannot be changed";
    }

    public static String summaryProblem(String summary) {
        return summary != null && summary.length() > 10000 ? "The summary is too long (10 000 characters at most)" : null;
    }

    public static String pointProblem(String category, String severity, String matter, String recommendation) {
        if (category == null || !CATEGORIES.contains(category)) return "Choose the kind of point";
        if (severity == null || !SEVERITIES.contains(severity)) return "Choose high, medium or low";
        if (matter == null || matter.isBlank()) return "Say what the point is";
        if (matter.length() > 5000) return "The point is too long (5 000 characters at most)";
        if (recommendation != null && recommendation.length() > 5000) return "The recommendation is too long (5 000 characters at most)";
        return null;
    }

    public static String issueProblem(String status, String teamRole, int points, String summary, LocalDate issuedOn, LocalDate today) {
        if (!"DRAFT".equals(status)) return "It has already been issued";
        if (teamRole == null || !ROLES.contains(teamRole)) return "Only a partner or manager on the engagement team can issue this";
        if (points == 0 && (summary == null || summary.isBlank())) return "Add at least one point or write a summary before issuing";
        if (issuedOn == null) return "Give the date it was issued";
        if (issuedOn.isAfter(today)) return "The date issued cannot be in the future";
        return null;
    }

    /** A response, a resolution or a reopening is dated and carries a note; none is possible before issue. */
    public static String eventProblem(String action, String communicationStatus, String pointStatus, String note, LocalDate onDate, LocalDate today) {
        if (!"ISSUED".equals(communicationStatus)) return "Responses can be recorded only after the communication is issued";
        if (note == null || note.isBlank()) return "RESOLVED".equals(action) ? "Record how it was resolved" : "REOPENED".equals(action) ? "Say why it is being reopened" : "Record the response";
        if (note.length() > 5000) return "The note is too long (5 000 characters at most)";
        if (onDate == null) return "Give the date";
        if (onDate.isAfter(today)) return "The date cannot be in the future";
        switch (action) {
            case "RESPONSE": return "RESOLVED".equals(pointStatus) ? "This point is resolved; reopen it first" : null;
            case "RESOLVED": return "RESOLVED".equals(pointStatus) ? "This point is already resolved" : null;
            case "REOPENED": return "RESOLVED".equals(pointStatus) ? null : "Only a resolved point can be reopened";
            default: return "Unknown action";
        }
    }

    /** The point's state after an event. */
    public static String nextStatus(String action) {
        switch (action) {
            case "RESPONSE": return "RESPONDED";
            case "RESOLVED": return "RESOLVED";
            default: return "OPEN";
        }
    }
}
