package za.co.handyflow.platform.desk.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Problems, changes and major incidents: how each moves from status to status and what must be filled in first.
 * Pure rules, no I/O. A message is returned when something is wrong, otherwise null.
 */
public final class DeskRecordRules {

    private DeskRecordRules() {}

    public static final String PROBLEM = "PROBLEM", CHANGE = "CHANGE", MAJOR_INCIDENT = "MAJOR_INCIDENT";
    public static final Set<String> KINDS = Set.of(PROBLEM, CHANGE, MAJOR_INCIDENT);
    public static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH", "URGENT");
    public static final Set<String> SEVERITIES = Set.of("SEV1", "SEV2", "SEV3");
    public static final Set<String> CHANGE_TYPES = Set.of("STANDARD", "NORMAL", "EMERGENCY");
    public static final Set<String> RISKS = Set.of("LOW", "MEDIUM", "HIGH");

    public static final int MAX_TITLE = 200, MAX_TEXT = 10_000, MAX_NOTE = 2_000, MAX_LINKS = 200;

    public static String prefix(String kind) {
        return switch (kind) {
            case PROBLEM -> "PRB";
            case CHANGE -> "CHG";
            case MAJOR_INCIDENT -> "MI";
            default -> throw new IllegalArgumentException("Unknown record kind");
        };
    }

    public static String label(String kind) {
        return switch (kind) {
            case PROBLEM -> "Problem";
            case CHANGE -> "Change";
            case MAJOR_INCIDENT -> "Major incident";
            default -> kind;
        };
    }

    public static String initialStatus(String kind) {
        return switch (kind) {
            case PROBLEM -> "NEW";
            case CHANGE -> "DRAFT";
            case MAJOR_INCIDENT -> "DECLARED";
            default -> throw new IllegalArgumentException("Unknown record kind");
        };
    }

    private static final Map<String, Set<String>> PROBLEM_FLOW = Map.of(
            "NEW", Set.of("INVESTIGATING", "CLOSED"),
            "INVESTIGATING", Set.of("KNOWN_ERROR", "RESOLVED", "CLOSED"),
            "KNOWN_ERROR", Set.of("INVESTIGATING", "RESOLVED", "CLOSED"),
            "RESOLVED", Set.of("CLOSED", "INVESTIGATING"),
            "CLOSED", Set.of());

    private static final Map<String, Set<String>> INCIDENT_FLOW = Map.of(
            "DECLARED", Set.of("INVESTIGATING", "CLOSED"),
            "INVESTIGATING", Set.of("IDENTIFIED", "MONITORING", "RESOLVED"),
            "IDENTIFIED", Set.of("INVESTIGATING", "MONITORING", "RESOLVED"),
            "MONITORING", Set.of("INVESTIGATING", "RESOLVED"),
            "RESOLVED", Set.of("CLOSED", "INVESTIGATING"),
            "CLOSED", Set.of());

    /** Approval (SUBMITTED to APPROVED or REJECTED) is a separate decision by the approver, so it is not listed here. */
    private static final Map<String, Set<String>> CHANGE_FLOW = Map.of(
            "DRAFT", Set.of("SUBMITTED", "CANCELLED"),
            "SUBMITTED", Set.of("CANCELLED"),
            "REJECTED", Set.of("DRAFT", "CANCELLED"),
            "APPROVED", Set.of("SCHEDULED", "CANCELLED"),
            "SCHEDULED", Set.of("IMPLEMENTING", "CANCELLED"),
            "IMPLEMENTING", Set.of("COMPLETED", "FAILED"),
            "COMPLETED", Set.of(),
            "FAILED", Set.of(),
            "CANCELLED", Set.of());

    /** The statuses a record can be moved to by hand from this one. */
    public static Set<String> allowedNext(String kind, String status) {
        Map<String, Set<String>> flow = switch (kind) {
            case PROBLEM -> PROBLEM_FLOW;
            case CHANGE -> CHANGE_FLOW;
            case MAJOR_INCIDENT -> INCIDENT_FLOW;
            default -> Map.of();
        };
        return flow.getOrDefault(status, Set.of());
    }

    public static boolean isFinished(String kind, String status) {
        return switch (kind) {
            case PROBLEM, MAJOR_INCIDENT -> "CLOSED".equals(status);
            case CHANGE -> Set.of("COMPLETED", "FAILED", "CANCELLED").contains(status);
            default -> false;
        };
    }

    /** What is known about a record when it is moved on. */
    public record Facts(String rootCause, String workaround, String resolution, String review, String note,
                        String changeType, String risk, Instant plannedStart, Instant plannedEnd,
                        String implementationPlan, String backoutPlan, String testPlan, UUID approverId, UUID requesterId) {}

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    /** Standard changes are pre-approved; every other change needs someone to approve it. */
    public static boolean needsApproval(String changeType) {
        return !"STANDARD".equals(changeType);
    }

    /** Status a submitted change lands in: a standard change is approved on the spot. */
    public static String statusAfterSubmit(String changeType) {
        return needsApproval(changeType) ? "SUBMITTED" : "APPROVED";
    }

    /** Whether the manual move from one status to another is allowed and has what it needs. */
    public static String transitionProblem(String kind, String from, String to, Facts f) {
        if (!allowedNext(kind, from).contains(to)) {
            return "A " + label(kind).toLowerCase() + " cannot go from " + from + " to " + to + ".";
        }
        switch (kind) {
            case PROBLEM -> {
                if ("KNOWN_ERROR".equals(to) && blank(f.workaround())) return "Record the workaround before marking this a known error.";
                if ("RESOLVED".equals(to) && (blank(f.rootCause()) || blank(f.resolution()))) return "Record the root cause and how it was resolved first.";
                if ("CLOSED".equals(to) && !"RESOLVED".equals(from) && blank(f.note())) return "Say why this problem is being closed without being resolved.";
            }
            case MAJOR_INCIDENT -> {
                if ("RESOLVED".equals(to) && blank(f.resolution())) return "Record how the incident was resolved first.";
                if ("CLOSED".equals(to) && "RESOLVED".equals(from) && blank(f.review())) return "Write the post-incident review before closing.";
                if ("CLOSED".equals(to) && "DECLARED".equals(from) && blank(f.note())) return "Say why this is being closed (for example a false alarm).";
            }
            case CHANGE -> {
                if ("SUBMITTED".equals(to)) return submitProblem(f);
                if ("SCHEDULED".equals(to) && (f.plannedStart() == null || f.plannedEnd() == null)) return "Set the planned start and end before scheduling.";
                if (("FAILED".equals(to) || "CANCELLED".equals(to)) && blank(f.note())) return "Say " + ("FAILED".equals(to) ? "what went wrong." : "why this change is being cancelled.");
            }
            default -> { }
        }
        return null;
    }

    /** What a change must have before it is submitted for approval. */
    public static String submitProblem(Facts f) {
        if (!CHANGE_TYPES.contains(f.changeType())) return "Choose the change type: standard, normal or emergency.";
        if (!RISKS.contains(f.risk())) return "Choose the risk: low, medium or high.";
        if (f.plannedStart() == null || f.plannedEnd() == null) return "Set the planned start and end.";
        if (!f.plannedEnd().isAfter(f.plannedStart())) return "The planned end must be after the planned start.";
        if (blank(f.implementationPlan())) return "Describe how the change will be done.";
        if (blank(f.backoutPlan())) return "Describe how to undo the change if it goes wrong.";
        if ("HIGH".equals(f.risk()) && blank(f.testPlan())) return "A high-risk change needs a test plan.";
        if ("STANDARD".equals(f.changeType()) && !"LOW".equals(f.risk())) return "A standard change must be low risk. Use a normal change instead.";
        if (needsApproval(f.changeType())) {
            if (f.approverId() == null) return "Choose who approves this change.";
            if (f.approverId().equals(f.requesterId())) return "The person who asked for a change cannot approve it.";
        }
        return null;
    }

    /** Basic field checks for creating or editing a record. */
    public static String detailsProblem(String kind, String title, String description, String priority, String severity) {
        if (!KINDS.contains(kind)) return "Unknown record type.";
        if (blank(title)) return "A title is required.";
        if (title.strip().length() > MAX_TITLE) return "The title can be at most " + MAX_TITLE + " characters.";
        if (description != null && description.length() > MAX_TEXT) return "The description is too long.";
        if (!blank(priority) && !PRIORITIES.contains(priority.strip().toUpperCase())) return "Priority must be low, normal, high or urgent.";
        if (MAJOR_INCIDENT.equals(kind) && !SEVERITIES.contains(severity == null ? "" : severity.strip().toUpperCase())) return "Choose the severity: SEV1, SEV2 or SEV3.";
        return null;
    }

    public static String textProblem(String label, String text, int max) {
        return text != null && text.length() > max ? label + " is too long (at most " + max + " characters)." : null;
    }

    /** Two planned windows overlap when each starts before the other ends. Touching ends do not overlap. */
    public static boolean overlaps(Instant aStart, Instant aEnd, Instant bStart, Instant bEnd) {
        if (aStart == null || aEnd == null || bStart == null || bEnd == null) return false;
        return aStart.isBefore(bEnd) && bStart.isBefore(aEnd);
    }

    /** Fields of a change's plan can only be edited while it is a draft or has been sent back. */
    public static boolean planEditable(String status) {
        return "DRAFT".equals(status) || "REJECTED".equals(status);
    }

    public static List<String> kindsInOrder() { return List.of(PROBLEM, CHANGE, MAJOR_INCIDENT); }
}
