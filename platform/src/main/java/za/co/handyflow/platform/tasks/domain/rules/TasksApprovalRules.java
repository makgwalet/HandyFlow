package za.co.handyflow.platform.tasks.domain.rules;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * The approver and department on a task. Pure, no database.
 *
 * A task with an approver can only be completed by that person or a Tasks administrator; the assignee asks for sign-off. The approver is never the
 * assignee. A task with no approver is untouched by any of this.
 */
public final class TasksApprovalRules {
    private TasksApprovalRules() {}

    public static final int DEPARTMENT_MAX = 100;

    private static boolean finished(String status) { return "DONE".equals(status) || "CANCELLED".equals(status); }

    /** Null when the approver may be set (or cleared with null). */
    public static String setApproverProblem(String taskStatus, UUID assignee, UUID approver, boolean approverIsActiveUser) {
        if (finished(taskStatus)) return "This task is already finished, so its approver cannot be changed.";
        if (approver == null) return null;
        if (!approverIsActiveUser) return "That person was not found among the active users of this company.";
        if (approver.equals(assignee)) return "The approver cannot be the person the task is assigned to.";
        return null;
    }

    /** Null when the task may be given to this person: they must not be its approver. */
    public static String assigneeProblem(UUID approver, UUID newAssignee) {
        if (approver != null && approver.equals(newAssignee)) return "This person is the approver of the task, so it cannot be assigned to them. Change the approver first.";
        return null;
    }

    /** Whether the person may finish the task. No approver: anyone who could before. With one: that person or a Tasks administrator. */
    public static boolean mayComplete(UUID approver, UUID actor, boolean tasksAdmin) {
        if (approver == null) return true;
        return tasksAdmin || (actor != null && actor.equals(approver));
    }

    public static String mayCompleteProblem(String approverName) {
        return "This task needs sign-off by " + (approverName == null || approverName.isBlank() ? "its approver" : approverName) + ". Ask for approval instead.";
    }

    /** Null when approval may be requested. */
    public static String requestProblem(UUID approver, String taskStatus) {
        if (finished(taskStatus)) return "This task is already finished.";
        if (approver == null) return "This task has no approver. Choose one first.";
        return null;
    }

    /** The department as HR holds it (case and spacing ignored), or empty when HR has no such department among employees still employed. */
    public static Optional<String> canonicalDepartment(String requested, List<String> known) {
        if (requested == null || requested.isBlank()) return Optional.empty();
        String want = requested.strip().toLowerCase(Locale.ROOT);
        return known.stream().filter(k -> k != null && k.strip().toLowerCase(Locale.ROOT).equals(want)).map(String::strip).findFirst();
    }

    public static String departmentProblem(String requested, List<String> known) {
        if (requested == null || requested.isBlank()) return null;   // clearing
        if (requested.strip().length() > DEPARTMENT_MAX) return "The department name is too long.";
        return canonicalDepartment(requested, known).isPresent() ? null : "That department was not found among the employees of this company.";
    }

    public static final int RETURN_COMMENT_MIN = 5;
    public static final int RETURN_COMMENT_MAX = 2000;
    public static final String APPROVAL_REQUESTED = "APPROVAL_REQUESTED";
    public static final String APPROVAL_RETURNED = "APPROVAL_RETURNED";

    /**
     * Null when the approver may send the task back. Only the approver (or a Tasks administrator) may; a request must be waiting; the comment says what to change.
     */
    public static String returnProblem(String taskStatus, UUID approver, UUID actor, boolean tasksAdmin, boolean requestWaiting, String comment, String approverName) {
        if (finished(taskStatus)) return "This task is already finished.";
        if (approver == null) return "This task has no approver.";
        if (!mayComplete(approver, actor, tasksAdmin)) return "Only " + (approverName == null || approverName.isBlank() ? "the approver" : approverName) + " or a Tasks administrator can send this task back.";
        if (!requestWaiting) return "Nobody has asked for sign-off, so there is nothing to send back.";
        String c = comment == null ? "" : comment.strip();
        if (c.length() < RETURN_COMMENT_MIN) return "Say what needs to change, in at least " + RETURN_COMMENT_MIN + " characters.";
        if (c.length() > RETURN_COMMENT_MAX) return "The comment can be at most " + RETURN_COMMENT_MAX + " characters.";
        return null;
    }

    /** The comment added to the task when it is sent back. */
    public static String returnCommentBody(String comment) { return "Sent back for changes: " + comment.strip(); }

    /** The history line when it is sent back: a short piece of the comment. */
    public static String returnActivityDetail(String comment) {
        String c = comment.strip().replaceAll("\\s+", " ");
        return c.length() <= 200 ? c : c.substring(0, 199) + "\u2026";
    }

    public static String requestNoticeTitle(String taskTitle) { return "Sign-off asked: " + taskTitle; }

    public static String requestNoticeMessage(String requesterName, String taskTitle) {
        return (blank(requesterName) ? "Someone" : requesterName) + " asked you to sign off \"" + taskTitle + "\".";
    }

    public static String returnNoticeTitle(String taskTitle) { return "Sent back for changes: " + taskTitle; }

    public static String returnNoticeMessage(String approverName, String taskTitle, String comment) {
        return (blank(approverName) ? "The approver" : approverName) + " sent \"" + taskTitle + "\" back: " + returnActivityDetail(comment);
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
