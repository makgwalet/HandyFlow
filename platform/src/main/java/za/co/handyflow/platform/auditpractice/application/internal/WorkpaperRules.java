package za.co.handyflow.platform.auditpractice.application.internal;

import java.util.Map;
import java.util.Set;

/** Rules for workpapers and review notes. Pure, so tested without Spring or a database. Which team roles may review is a workflow choice, not a standards claim. */
public final class WorkpaperRules {

    private WorkpaperRules() {}

    /** Team roles that may review, raise notes and lock. An associate prepares but does not review. */
    public static final Set<String> REVIEWER_TEAM_ROLES = Set.of("PARTNER", "MANAGER", "SUPERVISOR", "SENIOR", "QUALITY_REVIEWER");
    private static final Set<String> OPEN = Set.of("PLANNING", "FIELDWORK", "REVIEW", "REPORTING");
    private static final Map<String, Set<String>> NEXT = Map.of(
            "DRAFT", Set.of("PREPARED"),
            "PREPARED", Set.of("REVIEWED", "DRAFT"),
            "REVIEWED", Set.of("LOCKED", "DRAFT"),
            "LOCKED", Set.of());

    public static String openProblem(String engagementStatus) {
        return OPEN.contains(engagementStatus) ? null : "Workpapers can be changed only while the engagement is in planning, fieldwork, review or reporting";
    }

    public static String teamProblem(String teamRole) {
        return teamRole == null ? "Only someone on the engagement team can do this" : null;
    }

    public static String contentProblem(String title, String body) {
        if (title == null || title.isBlank()) return "Give the workpaper a title";
        if (title.trim().length() > 300) return "The title is too long (300 characters at most)";
        if (body != null && body.length() > 200_000) return "The workpaper is too long (200 000 characters at most)";
        return null;
    }

    public static String editProblem(String status) {
        return "DRAFT".equals(status) ? null : "Only a draft can be edited; return it to the preparer first";
    }

    /**
     * Moves a workpaper through draft, prepared, reviewed and locked. The reviewer is not the preparer and has a reviewing team role.
     * Reviewing needs no unanswered notes; locking needs every note cleared. Returning to draft needs the reason.
     */
    public static String moveProblem(String from, String to, String body, String note, Object actor, Object preparer, Object reviewer, String actorTeamRole, int openNotes, int uncleared) {
        if (to == null || !NEXT.containsKey(to)) return "Choose a status";
        if (!NEXT.getOrDefault(from, Set.of()).contains(to)) return "LOCKED".equals(from) ? "A locked workpaper cannot be changed" : "A workpaper cannot go from " + from.toLowerCase() + " to " + to.toLowerCase();
        String t = teamProblem(actorTeamRole);
        if (t != null) return t;
        switch (to) {
            case "PREPARED":
                if (body == null || body.isBlank()) return "Write the workpaper before signing it off as prepared";
                return null;
            case "REVIEWED":
                if (!REVIEWER_TEAM_ROLES.contains(actorTeamRole)) return "Only a reviewer on the team can review";
                if (actor != null && actor.equals(preparer)) return "Someone other than the preparer must review";
                if (openNotes > 0) return "Answer or clear the open review notes first";
                return null;
            case "LOCKED":
                if (!REVIEWER_TEAM_ROLES.contains(actorTeamRole)) return "Only a reviewer on the team can lock";
                if (uncleared > 0) return "Clear every review note before locking";
                return null;
            default: // back to draft
                if (!REVIEWER_TEAM_ROLES.contains(actorTeamRole)) return "Only a reviewer on the team can return it to the preparer";
                if (note == null || note.isBlank()) return "Say what needs to change";
                return null;
        }
    }

    public static String removeProblem(String status, int notes) {
        if (!"DRAFT".equals(status)) return "Only a draft can be removed";
        return notes > 0 ? "This workpaper has review notes and is kept for the record" : null;
    }

    public static String raiseProblem(String workpaperStatus, String note, String actorTeamRole) {
        if (!"PREPARED".equals(workpaperStatus) && !"REVIEWED".equals(workpaperStatus)) return "Review notes are raised on a workpaper that has been prepared";
        if (actorTeamRole == null || !REVIEWER_TEAM_ROLES.contains(actorTeamRole)) return "Only a reviewer on the team can raise a review note";
        if (note == null || note.isBlank()) return "Write the review note";
        if (note.length() > 5000) return "The note is too long (5 000 characters at most)";
        return null;
    }

    public static String respondProblem(String noteStatus, String response, String actorTeamRole) {
        String t = teamProblem(actorTeamRole);
        if (t != null) return t;
        if (!"OPEN".equals(noteStatus)) return "Only an open note can be answered";
        if (response == null || response.isBlank()) return "Write the response";
        if (response.length() > 5000) return "The response is too long (5 000 characters at most)";
        return null;
    }

    /** Only the person who raised the note clears it, once it has been answered. */
    public static String clearProblem(String noteStatus, Object raisedBy, Object actor) {
        if (!"ANSWERED".equals(noteStatus)) return "Only an answered note can be cleared";
        return raisedBy != null && raisedBy.equals(actor) ? null : "Only the person who raised the note can clear it";
    }
}
