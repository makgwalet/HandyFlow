package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Rules for the components of a group engagement. The firm writes its own instructions; scope names are labels, not a claim about any standard. */
public final class GroupComponentRules {
    private GroupComponentRules() {}

    public static final List<String> SCOPES = List.of("FULL_SCOPE", "SPECIFIED_PROCEDURES", "REVIEW", "GROUP_LEVEL_ONLY", "OTHER");

    public static String bodyProblem(String name, String kind, Object linkedEngagement, Object groupEngagement, String auditorName, String scope, BigDecimal materiality) {
        if (name == null || name.isBlank()) return "Give the component a name";
        if (name.trim().length() > 200) return "The name is too long (200 characters at most)";
        if ("INTERNAL".equals(kind)) {
            if (linkedEngagement == null) return "Choose the firm's engagement for this component";
            if (linkedEngagement.equals(groupEngagement)) return "A component cannot be the group engagement itself";
        } else if ("EXTERNAL".equals(kind)) {
            if (auditorName == null || auditorName.isBlank()) return "Name the component auditor";
        } else {
            return "Choose whether the component is the firm's own engagement or an outside auditor's";
        }
        if (scope == null || !SCOPES.contains(scope)) return "Choose a scope";
        if (materiality != null && materiality.signum() < 0) return "Component materiality cannot be negative";
        return null;
    }

    public static String editProblem(String status, LocalDate instructedOn) {
        if (!"ACTIVE".equals(status)) return "That component has been withdrawn";
        return instructedOn == null ? null : "Once instructed, the component cannot be changed; withdraw it and add a new one";
    }

    public static String instructProblem(String status, LocalDate instructedOn, String text, LocalDate on, LocalDate today) {
        if (!"ACTIVE".equals(status)) return "That component has been withdrawn";
        if (instructedOn != null) return "The component has already been instructed";
        if (text == null || text.isBlank()) return "Write the instruction";
        if (text.length() > 50_000) return "The instruction is too long (50 000 characters at most)";
        if (on == null) return "Give the date it was sent";
        if (on.isAfter(today)) return "The date cannot be in the future";
        return null;
    }

    public static String responseProblem(String status, LocalDate instructedOn, LocalDate responseOn, LocalDate on, String note, LocalDate today) {
        if (!"ACTIVE".equals(status)) return "That component has been withdrawn";
        if (instructedOn == null) return "Instruct the component before recording a response";
        if (responseOn != null) return "A response has already been recorded";
        if (note == null || note.isBlank()) return "Record what was received";
        if (on == null) return "Give the date it was received";
        if (on.isAfter(today)) return "The date cannot be in the future";
        if (on.isBefore(instructedOn)) return "It cannot be received before it was instructed";
        return null;
    }

    public static String withdrawProblem(String status, String reason) {
        if (!"ACTIVE".equals(status)) return "That component has already been withdrawn";
        if (reason == null || reason.isBlank()) return "Say why it is being withdrawn";
        return null;
    }
}
