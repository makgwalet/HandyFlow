package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.tasks.domain.rules.TasksApprovalRules;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Sign-off notice and "return with comments" (0990): the rules, and the wiring of the service, controller and notice types. */
class TasksApprovalReturnTest {
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-000000000001"), BOSS = UUID.fromString("00000000-0000-0000-0000-000000000002"), OTHER = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private static String src(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + p)); }
    private static String code(String s) { return s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", ""); }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static String method(String s, String sig) {
        int i = s.indexOf(sig); assertThat(i > -1).isTrue();
        int j = s.indexOf("\n    @Transactional", i + sig.length()); return s.substring(i, j < 0 ? s.length() : j);
    }
    private static String problem(String status, UUID approver, UUID actor, boolean admin, boolean waiting, String comment) {
        return TasksApprovalRules.returnProblem(status, approver, actor, admin, waiting, comment, "Thandi");
    }

    @Test
    void whoMayReturnATaskAndWhen() {
        assertThat(problem("IN_PROGRESS", BOSS, BOSS, false, true, "Please add the totals")).isNull();
        assertThat(problem("IN_PROGRESS", BOSS, OTHER, true, true, "Please add the totals")).isNull(); // a Tasks administrator
        assertThat(problem("IN_PROGRESS", BOSS, ME, false, true, "Please add the totals")).isEqualTo("Only Thandi or a Tasks administrator can send this task back.");
        assertThat(TasksApprovalRules.returnProblem("TODO", BOSS, ME, false, true, "Please add the totals", null)).isEqualTo("Only the approver or a Tasks administrator can send this task back.");
        assertThat(TasksApprovalRules.returnProblem("TODO", BOSS, ME, false, true, "Please add the totals", " ").contains("Only the approver")).isTrue();
        assertThat(problem("DONE", BOSS, BOSS, false, true, "Please add the totals")).isEqualTo("This task is already finished.");
        assertThat(problem("CANCELLED", BOSS, BOSS, true, true, "Please add the totals")).isEqualTo("This task is already finished.");
        assertThat(problem("TODO", null, BOSS, true, true, "Please add the totals")).isEqualTo("This task has no approver.");
        assertThat(problem("TODO", BOSS, null, false, true, "Please add the totals").startsWith("Only Thandi")).isTrue(); // no user identified
        assertThat(problem("TODO", BOSS, BOSS, false, false, "Please add the totals")).isEqualTo("Nobody has asked for sign-off, so there is nothing to send back.");
    }

    @Test
    void theCommentSaysWhatToChange() {
        assertThat(problem("TODO", BOSS, BOSS, false, true, null)).isEqualTo("Say what needs to change, in at least 5 characters.");
        assertThat(problem("TODO", BOSS, BOSS, false, true, "    ab   ")).isEqualTo("Say what needs to change, in at least 5 characters.");
        assertThat(problem("TODO", BOSS, BOSS, false, true, "abcd")).isEqualTo("Say what needs to change, in at least 5 characters.");
        assertThat(problem("TODO", BOSS, BOSS, false, true, " abcde ")).isNull();
        assertThat(problem("TODO", BOSS, BOSS, false, true, "x".repeat(2000))).isNull();
        assertThat(problem("TODO", BOSS, BOSS, false, true, "x".repeat(2001))).isEqualTo("The comment can be at most 2000 characters.");
        assertThat(problem("TODO", BOSS, BOSS, false, true, " ".repeat(10) + "abcde" + " ".repeat(2100))).isNull(); // spaces around do not count
    }

    @Test
    void wordsOfTheCommentHistoryAndNotices() {
        assertThat(TasksApprovalRules.returnCommentBody("  Add the totals ")).isEqualTo("Sent back for changes: Add the totals");
        assertThat(TasksApprovalRules.returnActivityDetail("  Add   the\n totals ")).isEqualTo("Add the totals");
        assertThat(TasksApprovalRules.returnActivityDetail("x".repeat(200))).isEqualTo("x".repeat(200));
        String cut = TasksApprovalRules.returnActivityDetail("x".repeat(201));
        assertThat(cut.length()).isEqualTo(200); assertThat(cut.endsWith("\u2026")).isTrue();
        assertThat(TasksApprovalRules.requestNoticeTitle("Close the month")).isEqualTo("Sign-off asked: Close the month");
        assertThat(TasksApprovalRules.requestNoticeMessage("Sipho", "Close the month")).isEqualTo("Sipho asked you to sign off \"Close the month\".");
        assertThat(TasksApprovalRules.requestNoticeMessage(null, "T").startsWith("Someone asked you")).isTrue();
        assertThat(TasksApprovalRules.requestNoticeMessage(" ", "T").startsWith("Someone asked you")).isTrue();
        assertThat(TasksApprovalRules.returnNoticeTitle("Close the month")).isEqualTo("Sent back for changes: Close the month");
        assertThat(TasksApprovalRules.returnNoticeMessage("Thandi", "Close the month", " Add totals ")).isEqualTo("Thandi sent \"Close the month\" back: Add totals");
        assertThat(TasksApprovalRules.returnNoticeMessage(null, "T", "Add totals").startsWith("The approver sent")).isTrue();
        assertThat(TasksApprovalRules.APPROVAL_REQUESTED).isEqualTo("APPROVAL_REQUESTED");
        assertThat(TasksApprovalRules.APPROVAL_RETURNED).isEqualTo("APPROVAL_RETURNED");
    }

    @Test
    void requestingApprovalTellsTheApproverOnce() throws Exception {
        String svc = code(src("tasks/application/internal/TasksApprovalService.java"));
        String m = method(svc, "public Assignment requestApproval");
        int upd = m.indexOf("UPDATE tasks SET approval_requested_at = NOW()");
        int act = m.indexOf("TasksApprovalRules.APPROVAL_REQUESTED");
        int note = m.indexOf("notice(tenantId, f, task.approver(), NotificationType.TASK_APPROVAL_REQUESTED");
        assertThat(upd > -1 && act > upd && note > act).isTrue();
        assertThat(m.contains("if (!task.approver().equals(actor))")).isTrue();
        assertThat(m.indexOf("if (!task.approver().equals(actor))") < note).isTrue();
        assertThat(m.contains("TasksApprovalRules.requestNoticeTitle(f.title()), TasksApprovalRules.requestNoticeMessage(requester, f.title())")).isTrue();
        assertThat(count(m, "notice(")).isEqualTo(1);
        assertThat(m.indexOf("requestProblem(") < upd).isTrue();
    }

    @Test
    void returningATaskClearsTheRequestAddsTheCommentAndTellsTheAssignee() throws Exception {
        String svc = code(src("tasks/application/internal/TasksApprovalService.java"));
        String m = method(svc, "public Assignment returnForChanges");
        m = m.substring(0, m.indexOf("private Facts facts")); // the method itself, not the helpers after it
        assertThat(m.contains("actor == null")).isTrue();
        int why = m.indexOf("TasksApprovalRules.returnProblem(f.status(), f.approver(), actor, isTasksAdmin(), f.requestedAt() != null, comment, userName(t, f.approver()))");
        int upd = m.indexOf("UPDATE tasks SET approval_requested_at = NULL");
        int com = m.indexOf("INSERT INTO task_comments");
        int act = m.indexOf("TasksApprovalRules.APPROVAL_RETURNED");
        int aud = m.indexOf("\"TASK_APPROVAL_RETURNED\"");
        int note = m.indexOf("notice(tenantId, f, f.assignee(), NotificationType.TASK_APPROVAL_RETURNED");
        assertThat(why > -1 && upd > why && com > upd && act > com && aud > act && note > aud).isTrue();
        assertThat(m.contains("if (f.assignee() != null && !f.assignee().equals(actor))")).isTrue();
        assertThat(m.contains("TasksApprovalRules.returnCommentBody(comment)")).isTrue();
        assertThat(m.contains("TasksApprovalRules.returnActivityDetail(comment)")).isTrue();
        assertThat(m.contains("TasksApprovalRules.returnNoticeTitle(f.title()), TasksApprovalRules.returnNoticeMessage(who, f.title(), comment)")).isTrue();
        assertThat(m.contains("tenant_id = ?") && m.contains("AND tenant_id = ?")).isTrue();
        assertThat(m.contains("status = ") || m.contains("moveToColumn")).isFalse(); // the task stays where it is
        assertThat(m.contains("approver_id")).isFalse(); // the approver is not changed
        assertThat(count(m, "notice(")).isEqualTo(1);
        // the lookup is company-scoped and ignores deleted tasks
        String f = method(svc, "private Facts facts");
        assertThat(f.contains("AND tenant_id = ? AND deleted_at IS NULL")).isTrue();
        assertThat(svc.contains("INSERT INTO task_activity (id, tenant_id, task_id, actor_id, actor_name, kind, detail)")).isTrue();
        assertThat(svc.contains("\"/tasks?board=\" + f.boardId() + \"&task=\" + f.id()")).isTrue();
        assertThat(svc.contains("catch (RuntimeException")).isFalse(); // a notice failure is not hidden inside a transaction
    }

    @Test
    void theEndpointIsGuardedAndOnlyForReturning() throws Exception {
        String c = code(src("tasks/api/TasksAssignmentController.java"));
        int at = c.indexOf("@PostMapping(\"/api/v1/tasks/{taskId}/return-approval\")");
        assertThat(at > -1).isTrue();
        String m = c.substring(at, c.indexOf("}", c.indexOf("approvals.returnForChanges", at)));
        assertThat(m.contains("@PreAuthorize(\"hasAnyAuthority('TASKS_CONTRIBUTE','TASKS_MANAGE','TASKS_ADMIN')\")")).isTrue();
        assertThat(m.contains("approvals.returnForChanges(TenantContext.getTenantIdAsObject(), taskId, b.comment(), TenantContext.getCurrentUserId())")).isTrue();
        assertThat(c.contains("record ReturnBody(String comment)")).isTrue();
    }

    @Test
    void theNoticesAreInAppOnly() throws Exception {
        String t = code(src("notifications/domain/model/NotificationType.java"));
        assertThat(t.contains("TASK_APPROVAL_REQUESTED(INFO, Set.of(IN_APP)),")).isTrue();
        assertThat(t.contains("TASK_APPROVAL_RETURNED(INFO, Set.of(IN_APP)),")).isTrue();
        assertThat(t.contains("TASK_ASSIGNED(INFO, Set.of(IN_APP, EMAIL)),")).isTrue(); // untouched
        String svc = code(src("tasks/application/internal/TasksApprovalService.java"));
        assertThat(svc.contains("NotificationType.TASK_ASSIGNED") || svc.contains("NotificationType.TASK_COMMENT_ADDED")).isFalse();
    }
}
