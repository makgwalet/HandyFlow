package za.co.handyflow.platform.property.domain.model;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/**
 * The lease lifecycle (PR-15), as pure rules. The "lifecycle value" of a lease is its stage while it is ACTIVE in a side process, otherwise its status.
 * Who may do a move depends on what the signed-in user holds: PROPERTY_ADMIN may do any manual move, PROPERTY_APPROVE is the reviewer, PROPERTY_MANAGE
 * prepares and runs the day-to-day moves. SIGNED, SCHEDULED, ACTIVE (from the signed states) and EXPIRED belong to the system only: nobody can type them.
 */
public final class LeaseLifecycleRules {
    private LeaseLifecycleRules() {}

    public static final Map<String, Set<String>> NEXT = Map.ofEntries(
            Map.entry("DRAFT", Set.of("UNDER_REVIEW", "CANCELLED")),
            Map.entry("UNDER_REVIEW", Set.of("DRAFT", "PENDING_SIGNATURES", "CANCELLED")),
            Map.entry("PENDING_SIGNATURES", Set.of("SIGNED", "DRAFT", "CANCELLED")),
            Map.entry("SIGNED", Set.of("SCHEDULED", "ACTIVE", "CANCELLED")),
            Map.entry("SCHEDULED", Set.of("ACTIVE", "CANCELLED")),
            Map.entry("ACTIVE", Set.of("NOTICE_GIVEN", "RENEWAL_PENDING", "TERMINATION_PENDING", "TERMINATED", "EXPIRED")),
            Map.entry("NOTICE_GIVEN", Set.of("ACTIVE", "TERMINATED")),
            Map.entry("RENEWAL_PENDING", Set.of("ACTIVE", "EXPIRED")),
            Map.entry("TERMINATION_PENDING", Set.of("ACTIVE", "TERMINATED")));

    /** Moves only the system may make (the signing flow, the start date, the end date). */
    private static final Set<String> SYSTEM_ONLY = Set.of("SIGNED", "SCHEDULED", "EXPIRED");

    /** Moves that need written supporting evidence as well as a reason. */
    private static final Set<String> NEEDS_EVIDENCE = Set.of("TERMINATED", "CANCELLED");

    public static boolean isStage(String v) { return "NOTICE_GIVEN".equals(v) || "RENEWAL_PENDING".equals(v) || "TERMINATION_PENDING".equals(v); }

    public static String effective(String status, String stage) { return stage != null && !stage.isBlank() ? stage : status; }

    /**
     * Null when the move is allowed, otherwise the problem in plain words.
     * @param actorPerms the signed-in user's permissions; ignored when system is true
     * @param sameAsSubmitter true when this user is the one who sent the lease for review (the reviewer must be someone else)
     * @param signaturesComplete true when both the landlord and the tenant have signed
     */
    public static String problem(String from, String to, Set<String> actorPerms, boolean system, String reason, String evidence,
                                 boolean sameAsSubmitter, boolean signaturesComplete, LocalDate startDate, LocalDate today) {
        Set<String> allowed = NEXT.get(from);
        if (allowed == null || !allowed.contains(to)) return "A lease cannot move from " + from + " to " + to + ".";
        if (system) {
            if ("SIGNED".equals(to) && !signaturesComplete) return "Both the landlord and the tenant must sign first.";
            if ("ACTIVE".equals(to) && ("SIGNED".equals(from) || "SCHEDULED".equals(from)) && startDate != null && startDate.isAfter(today))
                return "A lease cannot become active before its start date.";
            return null;
        }
        if (SYSTEM_ONLY.contains(to)) return to + " is set by the system, not by a person.";
        if ("ACTIVE".equals(to) && ("SIGNED".equals(from) || "SCHEDULED".equals(from))) return "A signed lease becomes active by itself on its start date.";
        boolean admin = actorPerms.contains("PROPERTY_ADMIN");
        boolean manage = admin || actorPerms.contains("PROPERTY_MANAGE");
        boolean review = admin || actorPerms.contains("PROPERTY_APPROVE");
        boolean ok;
        switch (to) {
            case "UNDER_REVIEW" -> ok = manage;
            case "PENDING_SIGNATURES" -> { ok = review; if (ok && !admin && sameAsSubmitter) return "Someone other than the person who sent it for review must approve it."; }
            case "DRAFT" -> ok = "UNDER_REVIEW".equals(from) ? review : manage;
            case "NOTICE_GIVEN", "RENEWAL_PENDING", "TERMINATION_PENDING" -> ok = manage;
            case "ACTIVE" -> ok = manage;           // back from a side process
            case "TERMINATED", "CANCELLED" -> ok = admin;
            default -> ok = false;
        }
        if (!ok) return "You do not have permission for this step.";
        if (!"UNDER_REVIEW".equals(to) && !"PENDING_SIGNATURES".equals(to) && (reason == null || reason.trim().length() < 3)) return "A reason is needed.";
        if (NEEDS_EVIDENCE.contains(to) && (evidence == null || evidence.trim().length() < 3)) return "Supporting evidence is needed (for example the notice, a letter or a reference).";
        return null;
    }

    /** What the system does next with a lease that has been fully signed: null when nothing, otherwise the next status. */
    public static String systemNext(String status, LocalDate startDate, LocalDate today) {
        if ("SIGNED".equals(status)) return startDate.isAfter(today) ? "SCHEDULED" : "ACTIVE";
        if ("SCHEDULED".equals(status) && !startDate.isAfter(today)) return "ACTIVE";
        return null;
    }
}
