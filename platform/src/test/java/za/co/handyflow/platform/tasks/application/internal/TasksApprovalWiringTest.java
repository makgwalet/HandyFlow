package za.co.handyflow.platform.tasks.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Reads the source to check the approver gate sits on every way into a done column, and the new endpoints are guarded and scoped to the company. */
class TasksApprovalWiringTest {
    private static String main(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/tasks/" + p)); }
    private static String code(String s) { return s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", ""); }
    private static String method(String s, String sig) {
        int i = s.indexOf(sig); assertThat(i > -1).isTrue();
        int j = s.indexOf("\n    @Transactional", i + sig.length()); return s.substring(i, j < 0 ? s.length() : j);
    }

    @Test
    void movingIntoADoneColumnAsksTheGateBeforeAnythingChanges() throws Exception {
        String m = method(code(main("application/internal/TasksService.java")), "public TaskResponse moveTask(TenantId tenantId, UUID taskId, MoveTaskRequest req, UUID actorId)");
        int gate = m.indexOf("approvals.requireMayComplete(tenantId, taskId, actorId)");
        assertThat(gate > -1).isTrue();
        assertThat(gate < m.indexOf("task.moveToColumn(")).isTrue();
        assertThat(m.substring(m.indexOf("if (approvals != null"), gate)).contains("!wasDone").contains("col.getCategory() == TaskCategory.DONE");
    }

    @Test
    void completingAsksTheGateBeforeAnythingChanges() throws Exception {
        String m = method(code(main("application/internal/TasksService.java")), "public TaskResponse completeTask(TenantId tenantId, UUID taskId, boolean canManage, UUID userId)");
        int gate = m.indexOf("approvals.requireMayComplete(tenantId, taskId, userId)");
        assertThat(gate > -1).isTrue();
        assertThat(gate < m.indexOf("task.moveToColumn(")).isTrue();
        assertThat(gate < m.indexOf("task.complete()")).isTrue();
        assertThat(m.contains("approvals != null && task.getCompletedAt() == null")).isTrue();
    }

    @Test
    void givingTheTaskToSomeoneChecksTheyAreNotTheApprover() throws Exception {
        String m = method(code(main("application/internal/TasksService.java")), "public TaskResponse updateTask(");
        assertThat(m.contains("approvals.requireAssigneeAllowed(tenantId, taskId, req.assigneeId())")).isTrue();
        assertThat(m.indexOf("requireAssigneeAllowed") < m.indexOf("task.update(")).isTrue();
    }

    @Test
    void theHookIsOptionalSoExistingTestsStillConstructTheService() throws Exception {
        String s = main("application/internal/TasksService.java");
        assertThat(Pattern.compile("@org\\.springframework\\.beans\\.factory\\.annotation\\.Autowired\\(required = false\\)\\s+private TasksApprovalService approvals;").matcher(s).find()).isTrue();
    }

    @Test
    void theControllerGuardsEveryEndpoint() throws Exception {
        String c = main("api/TasksAssignmentController.java");
        String[][] want = {
            {"@GetMapping(\"/api/v1/tasks/{taskId}/assignment\")", "hasAuthority('TASKS_READ')"},
            {"@PutMapping(\"/api/v1/tasks/{taskId}/approver\")", "hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')"},
            {"@PostMapping(\"/api/v1/tasks/{taskId}/request-approval\")", "hasAnyAuthority('TASKS_CONTRIBUTE','TASKS_MANAGE','TASKS_ADMIN')"},
            {"@GetMapping(\"/api/v1/tasks/waiting-for-me\")", "hasAuthority('TASKS_READ')"},
            {"@PutMapping(\"/api/v1/tasks/{taskId}/department\")", "hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')"},
            {"@GetMapping(\"/api/v1/tasks/department-options\")", "hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')"},
            {"@GetMapping(\"/api/v1/tasks/by-department\")", "hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')"},
        };
        for (String[] w : want) {
            int i = c.indexOf(w[0]); assertThat(i > -1).isTrue();
            String next = c.substring(i + w[0].length(), c.indexOf("\n", c.indexOf("@PreAuthorize", i) + 1));
            assertThat(next.contains("@PreAuthorize(\"" + w[1] + "\")")).isTrue();
        }
    }

    @Test
    void everyQueryIsScopedToTheCompanyAndEveryChangeIsAudited() throws Exception {
        String s = code(main("application/internal/TasksApprovalService.java"));
        for (String sql : new String[]{"SELECT status, assignee_id, approver_id FROM tasks WHERE id = ? AND tenant_id = ?",
                "UPDATE tasks SET approver_id = ?, approval_requested_at = NULL, updated_at = NOW() WHERE id = ? AND tenant_id = ?",
                "UPDATE tasks SET approval_requested_at = NOW(), updated_at = NOW() WHERE id = ? AND tenant_id = ?",
                "UPDATE tasks SET department = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ?",
                "SELECT approver_id FROM tasks WHERE id = ? AND tenant_id = ?",
                "WHERE tenant_id = ? AND approver_id = ? AND approval_requested_at IS NOT NULL AND deleted_at IS NULL AND status NOT IN ('DONE','CANCELLED')",
                "WHERE tenant_id = ? AND lower(department) = lower(?) AND deleted_at IS NULL AND status NOT IN ('DONE','CANCELLED')",
                "SELECT count(*) FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'"}) {
            assertThat(s.contains(sql)).isTrue();
        }
        for (String action : new String[]{"TASK_APPROVER_SET", "TASK_APPROVAL_REQUESTED", "TASK_DEPARTMENT_SET"}) assertThat(s.contains("\"" + action + "\"")).isTrue();
        assertThat(s.contains("AND status IN ('ACTIVE','ON_LEAVE')")).isTrue();
    }

    @Test
    void theGateRefusesWithAnAccessDeniedAndKnowsTasksAdmins() throws Exception {
        String s = code(main("application/internal/TasksApprovalService.java"));
        assertThat(Pattern.compile("if \\(TasksApprovalRules\\.mayComplete\\(approver, actor, isTasksAdmin\\(\\)\\)\\) return;\\s+throw new AccessDeniedException\\(TasksApprovalRules\\.mayCompleteProblem\\(userName\\(").matcher(s).find()).isTrue();
        assertThat(s.contains("\"TASKS_ADMIN\".equals(g.getAuthority())")).isTrue();
    }

    @Test
    void theMigrationOnlyAddsOptionalColumns() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1489__tasks_department_and_approver.sql")).replaceAll("(?m)^--.*$", "");
        for (String col : new String[]{"department VARCHAR(100)", "approver_id UUID", "approval_requested_at TIMESTAMPTZ"})
            assertThat(m.contains("ALTER TABLE tasks ADD COLUMN IF NOT EXISTS " + col + ";")).isTrue();
        for (String line : m.split("\n")) if (line.startsWith("ALTER TABLE")) assertThat(line.toUpperCase().contains("NOT NULL") || line.toUpperCase().contains("DEFAULT")).isFalse();
        assertThat(m.toUpperCase().contains("UPDATE ")).isFalse();
    }
}
