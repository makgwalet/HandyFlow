package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.List;

/** Rules for the firm's quality management register. The firm writes its own risks and responses; the area names are labels, not a statement of conformity with any standard. */
public final class QualityManagementRules {
    private QualityManagementRules() {}

    public static final List<String> AREAS = List.of("GOVERNANCE_AND_LEADERSHIP", "ETHICAL_REQUIREMENTS", "ACCEPTANCE_AND_CONTINUANCE", "ENGAGEMENT_PERFORMANCE",
            "RESOURCES", "INFORMATION_AND_COMMUNICATION", "MONITORING_AND_REMEDIATION", "OTHER");

    public static String riskProblem(String area, String description) {
        if (area == null || !AREAS.contains(area)) return "Choose an area";
        return textProblem(description, "Describe the risk");
    }

    public static String textProblem(String text, String emptyMessage) {
        if (text == null || text.isBlank()) return emptyMessage;
        if (text.length() > 5_000) return "That is too long (5 000 characters at most)";
        return null;
    }

    public static String activeProblem(String status) {
        return "ACTIVE".equals(status) ? null : "That item has been retired";
    }

    public static String retireProblem(String status, String reason) {
        if (!"ACTIVE".equals(status)) return "That item has already been retired";
        if (reason == null || reason.isBlank()) return "Say why it is being retired";
        return null;
    }

    public static String checkProblem(String responseStatus, String result, String note, LocalDate on, LocalDate today) {
        if (!"ACTIVE".equals(responseStatus)) return "That response has been retired";
        if (!"NO_ISSUES".equals(result) && !"ISSUES_NOTED".equals(result)) return "Choose a result";
        if ("ISSUES_NOTED".equals(result) && (note == null || note.isBlank())) return "Describe the issues noted";
        if (on == null) return "Give the date of the check";
        if (on.isAfter(today)) return "The date cannot be in the future";
        return null;
    }

    public static String startProblem(String status, String plan) {
        if (!"OPEN".equals(status)) return "Only an open deficiency can move to remediation";
        if (plan == null || plan.isBlank()) return "Write the remediation plan";
        return null;
    }

    public static String closeProblem(String status, Object raiser, Object closer, String note) {
        if (!"REMEDIATING".equals(status)) return "Only a deficiency under remediation can be closed";
        if (closer != null && closer.equals(raiser)) return "Someone other than the person who raised it must close it";
        if (note == null || note.isBlank()) return "Record what was done and how it was confirmed";
        return null;
    }
}
