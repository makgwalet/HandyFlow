package za.co.handyflow.platform.tasks.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.tasks.domain.rules.TasksApprovalRules;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The optional department and approver on a task (owner decisions, 23 Dec 2026). Nothing here changes a task that has neither. While a task has an
 * approver, only that person or a Tasks administrator can finish it; the assignee asks for sign-off. Every change is audited.
 */
@Service
@RequiredArgsConstructor
public class TasksApprovalService {

    private final JdbcTemplate jdbc;

    public record Assignment(UUID taskId, String department, UUID approverId, String approverName, Instant approvalRequestedAt) {}
    public record Waiting(UUID taskId, UUID boardId, String title, String status, LocalDate dueDate, UUID assigneeId, Instant requestedAt) {}
    public record DepartmentTask(UUID taskId, UUID boardId, String title, String status, LocalDate dueDate, UUID assigneeId) {}

    private record TaskRow(String status, UUID assignee, UUID approver) {}

    private TaskRow row(TenantId tenantId, UUID taskId) {
        List<TaskRow> r = jdbc.query("SELECT status, assignee_id, approver_id FROM tasks WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL",
                (rs, i) -> new TaskRow(rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)), taskId, tenantId.getValue());
        if (r.isEmpty()) throw new HandyFlowException("That task was not found.", HttpStatus.NOT_FOUND, "TASK_NOT_FOUND");
        return r.get(0);
    }

    private void audit(UUID tenant, UUID actor, String action, UUID taskId, String json) {
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, ?, ?::jsonb)",
                tenant, actor, action, "TASK", taskId, json);
    }

    private static String q(UUID id) { return id == null ? "null" : "\"" + id + "\""; }
    private static String q(String s) { return s == null ? "null" : "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }

    private String userName(UUID tenant, UUID userId) {
        if (userId == null) return null;
        List<String> n = jdbc.query("SELECT first_name || ' ' || last_name FROM users WHERE id = ? AND tenant_id = ?", (rs, i) -> rs.getString(1), userId, tenant);
        return n.isEmpty() ? null : n.get(0);
    }

    @Transactional(readOnly = true)
    public Assignment assignmentOf(TenantId tenantId, UUID taskId) {
        List<Assignment> r = jdbc.query("""
                SELECT t.id, t.department, t.approver_id, u.first_name || ' ' || u.last_name, t.approval_requested_at FROM tasks t
                  LEFT JOIN users u ON u.id = t.approver_id AND u.tenant_id = t.tenant_id
                 WHERE t.id = ? AND t.tenant_id = ? AND t.deleted_at IS NULL""",
                (rs, i) -> new Assignment(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4),
                        rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant()), taskId, tenantId.getValue());
        if (r.isEmpty()) throw new HandyFlowException("That task was not found.", HttpStatus.NOT_FOUND, "TASK_NOT_FOUND");
        return r.get(0);
    }

    @Transactional
    public Assignment setApprover(TenantId tenantId, UUID taskId, UUID approverId, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        UUID t = tenantId.getValue();
        TaskRow task = row(tenantId, taskId);
        boolean active = approverId != null && Integer.valueOf(1).equals(jdbc.queryForObject(
                "SELECT count(*) FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'", Integer.class, approverId, t));
        String why = TasksApprovalRules.setApproverProblem(task.status(), task.assignee(), approverId, active);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "INVALID_APPROVER");
        // A new approver starts a new sign-off: an earlier request does not carry over.
        jdbc.update("UPDATE tasks SET approver_id = ?, approval_requested_at = NULL, updated_at = NOW() WHERE id = ? AND tenant_id = ?", approverId, taskId, t);
        audit(t, actor, "TASK_APPROVER_SET", taskId, "{\"before\":" + q(task.approver()) + ",\"after\":" + q(approverId) + "}");
        return assignmentOf(tenantId, taskId);
    }

    /** The assignee (or a manager) says the task is ready for sign-off. */
    @Transactional
    public Assignment requestApproval(TenantId tenantId, UUID taskId, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        TaskRow task = row(tenantId, taskId);
        String why = TasksApprovalRules.requestProblem(task.approver(), task.status());
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "INVALID_APPROVAL_REQUEST");
        jdbc.update("UPDATE tasks SET approval_requested_at = NOW(), updated_at = NOW() WHERE id = ? AND tenant_id = ?", taskId, tenantId.getValue());
        audit(tenantId.getValue(), actor, "TASK_APPROVAL_REQUESTED", taskId, "{\"approver\":" + q(task.approver()) + "}");
        return assignmentOf(tenantId, taskId);
    }

    /** Called before a task is finished. Refuses unless there is no approver, or the person is the approver or a Tasks administrator. */
    @Transactional(readOnly = true)
    public void requireMayComplete(TenantId tenantId, UUID taskId, UUID actor) {
        List<UUID> a = jdbc.query("SELECT approver_id FROM tasks WHERE id = ? AND tenant_id = ?", (rs, i) -> rs.getObject(1, UUID.class), taskId, tenantId.getValue());
        UUID approver = a.isEmpty() ? null : a.get(0);
        if (TasksApprovalRules.mayComplete(approver, actor, isTasksAdmin())) return;
        throw new AccessDeniedException(TasksApprovalRules.mayCompleteProblem(userName(tenantId.getValue(), approver)));
    }

    /** Called when a task is given to someone: they must not be its approver. */
    @Transactional(readOnly = true)
    public void requireAssigneeAllowed(TenantId tenantId, UUID taskId, UUID newAssignee) {
        List<UUID> a = jdbc.query("SELECT approver_id FROM tasks WHERE id = ? AND tenant_id = ?", (rs, i) -> rs.getObject(1, UUID.class), taskId, tenantId.getValue());
        String why = TasksApprovalRules.assigneeProblem(a.isEmpty() ? null : a.get(0), newAssignee);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "INVALID_ASSIGNEE");
    }

    private static boolean isTasksAdmin() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> "TASKS_ADMIN".equals(g.getAuthority()));
    }

    /** Open tasks waiting for this person's sign-off, oldest request first. */
    @Transactional(readOnly = true)
    public List<Waiting> waitingFor(TenantId tenantId, UUID userId) {
        return jdbc.query("""
                SELECT id, board_id, title, status, due_date, assignee_id, approval_requested_at FROM tasks
                 WHERE tenant_id = ? AND approver_id = ? AND approval_requested_at IS NOT NULL AND deleted_at IS NULL AND status NOT IN ('DONE','CANCELLED')
                 ORDER BY approval_requested_at, title LIMIT 200""",
                (rs, i) -> new Waiting(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                        rs.getDate(5) == null ? null : rs.getDate(5).toLocalDate(), rs.getObject(6, UUID.class), rs.getTimestamp(7).toInstant()),
                tenantId.getValue(), userId);
    }

    /** Departments that can be chosen: those of employees still employed. */
    @Transactional(readOnly = true)
    public List<String> departmentOptions(TenantId tenantId) {
        return jdbc.query("""
                SELECT DISTINCT trim(department) FROM hr_employees
                 WHERE tenant_id = ? AND deleted_at IS NULL AND status IN ('ACTIVE','ON_LEAVE') AND department IS NOT NULL AND trim(department) <> ''
                 ORDER BY 1 LIMIT 200""", (rs, i) -> rs.getString(1), tenantId.getValue());
    }

    @Transactional
    public Assignment setDepartment(TenantId tenantId, UUID taskId, String department, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        UUID t = tenantId.getValue();
        TaskRow task = row(tenantId, taskId);
        List<String> known = departmentOptions(tenantId);
        String why = TasksApprovalRules.departmentProblem(department, known);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "INVALID_DEPARTMENT");
        String value = TasksApprovalRules.canonicalDepartment(department, known).orElse(null);
        String before = jdbc.query("SELECT department FROM tasks WHERE id = ? AND tenant_id = ?", rs -> rs.next() ? rs.getString(1) : null, taskId, t);
        jdbc.update("UPDATE tasks SET department = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ?", value, taskId, t);
        audit(t, actor, "TASK_DEPARTMENT_SET", taskId, "{\"before\":" + q(before) + ",\"after\":" + q(value) + "}");
        return assignmentOf(tenantId, taskId);
    }

    /** Open tasks for a department. Changes nothing. */
    @Transactional(readOnly = true)
    public List<DepartmentTask> openForDepartment(TenantId tenantId, String department) {
        if (department == null || department.isBlank()) return List.of();
        return jdbc.query("""
                SELECT id, board_id, title, status, due_date, assignee_id FROM tasks
                 WHERE tenant_id = ? AND lower(department) = lower(?) AND deleted_at IS NULL AND status NOT IN ('DONE','CANCELLED')
                 ORDER BY due_date NULLS LAST, title LIMIT 500""",
                (rs, i) -> new DepartmentTask(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                        rs.getDate(5) == null ? null : rs.getDate(5).toLocalDate(), rs.getObject(6, UUID.class)),
                tenantId.getValue(), department.strip());
    }
}
