package za.co.handyflow.platform.tasks.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.UserRecipientResolver;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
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
    private final NotificationService notificationService;
    private final UserRecipientResolver userRecipientResolver;

    public record Assignment(UUID taskId, String department, UUID approverId, String approverName, Instant approvalRequestedAt) {}
    public record Waiting(UUID taskId, UUID boardId, String title, String status, LocalDate dueDate, UUID assigneeId, Instant requestedAt) {}
    public record DepartmentTask(UUID taskId, UUID boardId, String title, String status, LocalDate dueDate, UUID assigneeId) {}

    private record TaskRow(String status, UUID assignee, UUID approver) {}
    private record Facts(UUID id, String title, UUID boardId, UUID assignee, UUID approver, String status, Instant requestedAt) {}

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
        Facts f = facts(tenantId, taskId);
        String requester = userName(tenantId.getValue(), actor);
        activity(tenantId.getValue(), taskId, actor, requester, TasksApprovalRules.APPROVAL_REQUESTED, null);
        // The approver is told once, unless they asked themselves (an administrator may be both).
        if (!task.approver().equals(actor)) {
            notice(tenantId, f, task.approver(), NotificationType.TASK_APPROVAL_REQUESTED, TasksApprovalRules.requestNoticeTitle(f.title()), TasksApprovalRules.requestNoticeMessage(requester, f.title()));
        }
        return assignmentOf(tenantId, taskId);
    }

    /** The approver sends the task back with a comment: the request is cleared, the comment is added to the task, and the person doing the work is told. */
    @Transactional
    public Assignment returnForChanges(TenantId tenantId, UUID taskId, String comment, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        UUID t = tenantId.getValue();
        Facts f = facts(tenantId, taskId);
        String why = TasksApprovalRules.returnProblem(f.status(), f.approver(), actor, isTasksAdmin(), f.requestedAt() != null, comment, userName(t, f.approver()));
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "INVALID_APPROVAL_RETURN");
        String who = userName(t, actor);
        jdbc.update("UPDATE tasks SET approval_requested_at = NULL, updated_at = NOW() WHERE id = ? AND tenant_id = ?", taskId, t);
        jdbc.update("INSERT INTO task_comments (id, task_id, tenant_id, author_id, author_name, body) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), taskId, t, actor, who == null ? "Team Member" : who, TasksApprovalRules.returnCommentBody(comment));
        activity(t, taskId, actor, who, TasksApprovalRules.APPROVAL_RETURNED, TasksApprovalRules.returnActivityDetail(comment));
        audit(t, actor, "TASK_APPROVAL_RETURNED", taskId, "{\"assignee\":" + q(f.assignee()) + "}");
        if (f.assignee() != null && !f.assignee().equals(actor)) {
            notice(tenantId, f, f.assignee(), NotificationType.TASK_APPROVAL_RETURNED, TasksApprovalRules.returnNoticeTitle(f.title()), TasksApprovalRules.returnNoticeMessage(who, f.title(), comment));
        }
        return assignmentOf(tenantId, taskId);
    }

    private Facts facts(TenantId tenantId, UUID taskId) {
        List<Facts> r = jdbc.query("SELECT id, title, board_id, assignee_id, approver_id, status, approval_requested_at FROM tasks WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL",
                (rs, i) -> new Facts(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                        rs.getTimestamp(7) == null ? null : rs.getTimestamp(7).toInstant()), taskId, tenantId.getValue());
        if (r.isEmpty()) throw new HandyFlowException("That task was not found.", HttpStatus.NOT_FOUND, "TASK_NOT_FOUND");
        return r.get(0);
    }

    private void activity(UUID tenant, UUID taskId, UUID actor, String actorName, String kind, String detail) {
        jdbc.update("INSERT INTO task_activity (id, tenant_id, task_id, actor_id, actor_name, kind, detail) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), tenant, taskId, actor, actorName == null ? "Team Member" : actorName, kind, detail);
    }

    /** One in-app notice to one person. */
    private void notice(TenantId tenantId, Facts f, UUID userId, NotificationType type, String title, String message) {
        Recipient recipient = userRecipientResolver.resolveUser(tenantId, userId).orElse(null);
        if (recipient == null) return;
        notificationService.send(NotificationRequest.builder().tenantId(tenantId).type(type).title(title).message(message)
                .actionUrl("/tasks?board=" + f.boardId() + "&task=" + f.id()).sourceModule("tasks").sourceEntityId(f.id().toString()).recipient(recipient).build());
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
