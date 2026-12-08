package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The life of an engagement (V1135). Pure logic, no database.
 * <ul>
 *   <li>PLANNING to FIELDWORK is requested and a different approver accepts it (the same exception as elsewhere: the requester may approve with a recorded reason).</li>
 *   <li>To be ready to start: objectives and scope are written, a Head of Internal Audit or Audit Manager is on the team, and every team member has
 *       declared whether they have a conflict.</li>
 *   <li>A declared conflict does not stop a request, but approving needs a recorded reason of 10 to 500 characters.</li>
 *   <li>FIELDWORK to REPORTING and back are moves by an audit manager. REPORTING to CLOSED needs an issued report, or a recorded reason of 10 to 500 characters.</li>
 * </ul>
 */
public final class EngagementLifecycleRules {
    private EngagementLifecycleRules() {}

    public static final int MIN_TEXT = 10, MAX_TEXT = 500;
    public static final String NOT_READY_CODE = "ENGAGEMENT_NOT_READY", CONFLICT_CODE = "CONFLICT_ACCEPTANCE_REQUIRED", INVALID_MOVE_CODE = "INVALID_ENGAGEMENT_MOVE",
            INVALID_DECLARATION_CODE = "INVALID_DECLARATION";
    public static final List<String> LEADS = List.of("HEAD_OF_INTERNAL_AUDIT", "AUDIT_MANAGER");

    public record Member(UUID userId, String name, String role) {}

    /** What stops an engagement from starting, in words the person can act on. Empty when it is ready. */
    public static List<String> readiness(String objectives, String scope, List<Member> team, Map<UUID, Boolean> latestDeclaration) {
        List<String> p = new ArrayList<>();
        if (blank(objectives)) p.add("Write the engagement's objectives.");
        if (blank(scope)) p.add("Write the engagement's scope.");
        if (team == null || team.stream().noneMatch(m -> LEADS.contains(m.role()))) p.add("Assign a Head of Internal Audit or an Audit Manager.");
        if (team != null) for (Member m : team)
            if (!latestDeclaration.containsKey(m.userId())) p.add(m.name() + " has not declared whether they have a conflict of interest.");
        return p;
    }

    /** Team members whose latest declaration is a conflict. */
    public static List<Member> conflicted(List<Member> team, Map<UUID, Boolean> latestDeclaration) {
        List<Member> out = new ArrayList<>();
        if (team != null) for (Member m : team) if (Boolean.TRUE.equals(latestDeclaration.get(m.userId()))) out.add(m);
        return out;
    }

    public static String declarationProblem(boolean hasConflict, String description) {
        if (!hasConflict) return null;
        String c = description == null ? "" : description.trim();
        return c.length() < MIN_TEXT || c.length() > MAX_TEXT ? "Describe the conflict in " + MIN_TEXT + " to " + MAX_TEXT + " characters." : null;
    }

    /** Null when a start may be requested. */
    public static String requestProblem(String status, List<String> readinessProblems) {
        if (!"PLANNING".equals(status)) return "Only an engagement in planning can be started. This one is in " + status.toLowerCase() + ".";
        if (!readinessProblems.isEmpty()) return "Not ready to start: " + String.join(" ", readinessProblems);
        return null;
    }

    public static OverrideRequestRules.Decision approval(UUID requestedBy, UUID approver, String note) {
        return OverrideRequestRules.approval(requestedBy, approver, note);
    }

    /** Null when the approval may go ahead; otherwise why not. With conflicts declared, a recorded reason is needed. */
    public static String conflictProblem(int conflicts, String note) {
        if (conflicts == 0) return null;
        String c = note == null ? "" : note.trim();
        return c.length() < MIN_TEXT || c.length() > MAX_TEXT
                ? conflicts + (conflicts == 1 ? " team member has" : " team members have") + " declared a conflict. Approve only with a recorded reason of "
                + MIN_TEXT + " to " + MAX_TEXT + " characters saying how it is handled." : null;
    }

    public static String rejectProblem(String note) { return OverrideRequestRules.rejectProblem(note); }

    /** Null when the move is allowed. {@code issuedReport} is whether the engagement has an issued report. */
    public static String moveProblem(String from, String to, boolean issuedReport, String reason) {
        boolean ok = ("FIELDWORK".equals(from) && "REPORTING".equals(to)) || ("REPORTING".equals(from) && "FIELDWORK".equals(to))
                || ("REPORTING".equals(from) && "CLOSED".equals(to));
        if (!ok) return "An engagement cannot go from " + from.toLowerCase() + " to " + (to == null ? "that" : to.toLowerCase())
                + ". Starting is requested and approved; after that it can go to reporting, back to fieldwork, and be closed from reporting.";
        String c = reason == null ? "" : reason.trim();
        boolean reasoned = c.length() >= MIN_TEXT && c.length() <= MAX_TEXT;
        if ("CLOSED".equals(to) && !issuedReport && !reasoned)
            return "No report has been issued for this engagement. Close it only with a recorded reason of " + MIN_TEXT + " to " + MAX_TEXT + " characters.";
        if ("FIELDWORK".equals(to) && !reasoned) return "Say why the engagement goes back to fieldwork (" + MIN_TEXT + " to " + MAX_TEXT + " characters).";
        return null;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
