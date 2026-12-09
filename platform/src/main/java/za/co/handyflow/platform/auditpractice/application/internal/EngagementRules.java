package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rules for a firm's engagements: states and moves, acceptance, who may approve, team roles and independence.
 * Pure, so tested without Spring or a database. Standards are labels only; the firm's own policy decides what is required.
 */
public final class EngagementRules {

    private EngagementRules() {}

    public static final List<String> TYPES = List.of("AUDIT", "REVIEW", "AGREED_UPON_PROCEDURES", "OTHER_ASSURANCE");
    public static final List<String> RISK = List.of("LOW", "MEDIUM", "HIGH");
    public static final List<String> TEAM_ROLES = List.of("PARTNER", "MANAGER", "SUPERVISOR", "SENIOR", "ASSOCIATE", "SPECIALIST", "QUALITY_REVIEWER");

    public static final String PROPOSAL = "PROPOSAL", ACCEPTANCE_PENDING = "ACCEPTANCE_PENDING", ACCEPTED = "ACCEPTED", DECLINED = "DECLINED",
            PLANNING = "PLANNING", FIELDWORK = "FIELDWORK", REVIEW = "REVIEW", REPORTING = "REPORTING", COMPLETED = "COMPLETED", ARCHIVED = "ARCHIVED";

    /** Moves a person may make with the status button. Acceptance moves happen only through the acceptance decision. */
    private static final Map<String, Set<String>> MANUAL = Map.of(
            ACCEPTED, Set.of(PLANNING),
            PLANNING, Set.of(FIELDWORK),
            FIELDWORK, Set.of(REVIEW),
            REVIEW, Set.of(REPORTING, FIELDWORK),
            REPORTING, Set.of(COMPLETED, REVIEW),
            COMPLETED, Set.of(ARCHIVED));

    /** Firm roles that may approve an acceptance or resolve an independence threat. */
    public static final Set<String> APPROVER_ROLES = Set.of("ENGAGEMENT_PARTNER", "MANAGING_PARTNER", "QUALITY_MANAGEMENT_PARTNER", "FIRM_OWNER");

    /** Which firm roles may take which place on an engagement team. */
    private static final Map<String, Set<String>> TEAM_ROLE_FIRM_ROLES = Map.of(
            "PARTNER", Set.of("ENGAGEMENT_PARTNER", "MANAGING_PARTNER"),
            "MANAGER", Set.of("ENGAGEMENT_MANAGER"),
            "SUPERVISOR", Set.of("AUDIT_SUPERVISOR"),
            "SENIOR", Set.of("SENIOR_AUDITOR"),
            "ASSOCIATE", Set.of("AUDIT_ASSOCIATE"),
            "SPECIALIST", Set.of("TECHNICAL_SPECIALIST", "IT_AUDIT_SPECIALIST", "TAX_SPECIALIST", "DATA_ANALYST"),
            "QUALITY_REVIEWER", Set.of("INDEPENDENT_REVIEWER", "QUALITY_MANAGEMENT_PARTNER"));

    public static String typeProblem(String type) {
        return type != null && TYPES.contains(type) ? null : "Engagement type must be one of " + String.join(", ", TYPES);
    }

    public static String periodProblem(LocalDate start, LocalDate end) {
        if (start == null || end == null) return "Give the period start and end";
        return end.isBefore(start) ? "The period cannot end before it starts" : null;
    }

    public static String manualMoveProblem(String from, String to) {
        if (from == null || to == null) return "Status is required";
        if (MANUAL.getOrDefault(from, Set.of()).contains(to)) return null;
        return "An engagement cannot move from " + from + " to " + to + " here";
    }

    /** What must be filled in before acceptance goes to an approver. */
    public static String acceptanceSubmitProblem(Boolean integrity, Boolean competence, Boolean resources, Boolean conflicts, String risk, String notes) {
        if (integrity == null || competence == null || resources == null || conflicts == null) return "Answer all four acceptance questions";
        if (risk == null || !RISK.contains(risk)) return "Give a risk rating: " + String.join(", ", RISK);
        if ("HIGH".equals(risk) && (notes == null || notes.isBlank())) return "A high risk rating needs a note explaining it";
        return null;
    }

    /** The approver must be someone other than the person who asked, holding an approving firm role. */
    public static String approverProblem(Object requestedBy, Object approver, Collection<String> approverFirmRoles) {
        if (approver == null) return "Sign in to approve";
        if (approver.equals(requestedBy)) return "Someone other than the person who asked must decide";
        for (String r : approverFirmRoles) if (APPROVER_ROLES.contains(r)) return null;
        return "Only a partner, the quality management partner or the firm owner can decide";
    }

    /** Approval needs all four answers to be yes; anything else must be declined or reworked. */
    public static String approvalProblem(boolean integrity, boolean competence, boolean resources, boolean conflicts) {
        return integrity && competence && resources && conflicts ? null : "Every acceptance question must be answered yes to approve; otherwise decline";
    }

    public static String teamRoleProblem(String teamRole, String memberFirmRole) {
        if (teamRole == null || !TEAM_ROLES.contains(teamRole)) return "Team role must be one of " + String.join(", ", TEAM_ROLES);
        Set<String> ok = TEAM_ROLE_FIRM_ROLES.get(teamRole);
        return ok.contains(memberFirmRole) ? null : "A person with firm role " + memberFirmRole + " cannot take the " + teamRole + " place";
    }

    public static String independenceDeclareProblem(String status, String threat) {
        if (!"INDEPENDENT".equals(status) && !"THREAT".equals(status)) return "Declare INDEPENDENT, or THREAT with a description";
        if ("THREAT".equals(status) && (threat == null || threat.isBlank())) return "Describe the threat";
        return null;
    }

    public static String independenceResolveProblem(String resolution, String safeguards) {
        if (!"ACCEPTED_WITH_SAFEGUARDS".equals(resolution) && !"REMOVE_FROM_TEAM".equals(resolution)) return "Resolve with ACCEPTED_WITH_SAFEGUARDS or REMOVE_FROM_TEAM";
        if ("ACCEPTED_WITH_SAFEGUARDS".equals(resolution) && (safeguards == null || safeguards.isBlank())) return "Describe the safeguards";
        return null;
    }

    /** A declaration clears a person when they are independent, or a threat was accepted with safeguards. */
    public static boolean cleared(String status, String resolution) {
        return "INDEPENDENT".equals(status) || ("THREAT".equals(status) && "ACCEPTED_WITH_SAFEGUARDS".equals(resolution));
    }

    /**
     * What stops an engagement starting planning. {@code teamRoles} are the roles of the active team; {@code independence} maps each active team
     * member to a state: "CLEARED", "OPEN_THREAT" or "NOT_DECLARED". An empty list means planning may start.
     */
    public static List<String> startBlockers(Collection<String> teamRoles, Map<String, String> independence) {
        List<String> out = new ArrayList<>();
        if (!teamRoles.contains("PARTNER")) out.add("Add an engagement partner to the team");
        for (Map.Entry<String, String> e : independence.entrySet()) {
            if ("NOT_DECLARED".equals(e.getValue())) out.add(e.getKey() + " has not declared independence");
            else if ("OPEN_THREAT".equals(e.getValue())) out.add(e.getKey() + " has an unresolved independence threat");
        }
        return out;
    }
}
