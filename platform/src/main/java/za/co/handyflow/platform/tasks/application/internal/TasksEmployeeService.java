package za.co.handyflow.platform.tasks.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.tasks.domain.rules.TasksEmployeeRules;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The optional employee on a task (owner decision, 23 Dec 2026). The task's assignee stays a platform user; the employee is a second, optional
 * reference, checked to be in the same company and still employed. When an employee leaves, nothing is deleted: the reference and the task history
 * stay, and {@link #openFor} lists the open tasks so they can be reassigned or closed.
 */
@Service
@RequiredArgsConstructor
public class TasksEmployeeService {

    private final JdbcTemplate jdbc;

    public record EmployeeTask(UUID id, UUID boardId, String title, String status, LocalDate dueDate, UUID assigneeId) {}
    public record Link(UUID taskId, UUID employeeId, String employeeName) {}
    public record EmployeeOption(UUID id, String name, String jobTitle) {}
    public record LeaverTask(UUID taskId, UUID boardId, String boardName, String title, String status, LocalDate dueDate, UUID assigneeId,
                             UUID employeeId, String employeeName, String employeeStatus) {}

    @Transactional
    public Link set(TenantId tenantId, UUID taskId, UUID employeeId, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        UUID t = tenantId.getValue();
        Integer task = jdbc.queryForObject("SELECT count(*) FROM tasks WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, taskId, t);
        if (task == null || task == 0) throw new HandyFlowException("That task was not found.", HttpStatus.NOT_FOUND, "TASK_NOT_FOUND");
        String name = null;
        if (employeeId != null) {
            List<String[]> e = jdbc.query("SELECT status, deleted_at IS NOT NULL, first_name || ' ' || last_name FROM hr_employees WHERE id = ? AND tenant_id = ?",
                    (rs, i) -> new String[]{rs.getString(1), rs.getBoolean(2) ? "1" : "0", rs.getString(3)}, employeeId, t);
            String why = e.isEmpty() ? TasksEmployeeRules.problem(null, false) : TasksEmployeeRules.problem(e.get(0)[0], "1".equals(e.get(0)[1]));
            if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "INVALID_EMPLOYEE");
            name = e.get(0)[2];
        }
        UUID before = jdbc.query("SELECT employee_id FROM tasks WHERE id = ? AND tenant_id = ?", rs -> rs.next() ? rs.getObject(1, UUID.class) : null, taskId, t);
        jdbc.update("UPDATE tasks SET employee_id = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ?", employeeId, taskId, t);
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, ?, ?::jsonb)",
                t, actor, "TASK_EMPLOYEE_LINK_SET", "TASK", taskId,
                "{\"before\":" + (before == null ? "null" : "\"" + before + "\"") + ",\"after\":" + (employeeId == null ? "null" : "\"" + employeeId + "\"") + "}");
        return new Link(taskId, employeeId, name);
    }

    /** The open tasks that refer to an employee, for reassigning or closing when they leave. Nothing is changed. */
    @Transactional(readOnly = true)
    public List<EmployeeTask> openFor(TenantId tenantId, UUID employeeId) {
        return jdbc.query("""
                SELECT id, board_id, title, status, due_date, assignee_id FROM tasks
                 WHERE tenant_id = ? AND employee_id = ? AND deleted_at IS NULL AND status NOT IN ('DONE','CANCELLED')
                 ORDER BY due_date NULLS LAST, title LIMIT 500""",
                (rs, i) -> new EmployeeTask(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                        rs.getDate(5) == null ? null : rs.getDate(5).toLocalDate(), rs.getObject(6, UUID.class)),
                tenantId.getValue(), employeeId);
    }

    /** The employee a task is linked to (empty link when none). */
    @Transactional(readOnly = true)
    public Link linkOf(TenantId tenantId, UUID taskId) {
        List<Link> r = jdbc.query("""
                SELECT t.id, t.employee_id, e.first_name || ' ' || e.last_name FROM tasks t
                  LEFT JOIN hr_employees e ON e.id = t.employee_id AND e.tenant_id = t.tenant_id
                 WHERE t.id = ? AND t.tenant_id = ? AND t.deleted_at IS NULL""",
                (rs, i) -> new Link(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)), taskId, tenantId.getValue());
        if (r.isEmpty()) throw new HandyFlowException("That task was not found.", HttpStatus.NOT_FOUND, "TASK_NOT_FOUND");
        return r.get(0);
    }

    /** Employees who can be linked: names and job titles only, still employed, optional name filter. */
    @Transactional(readOnly = true)
    public List<EmployeeOption> options(TenantId tenantId, String q) {
        String like = q == null || q.isBlank() ? "%" : "%" + q.trim().toLowerCase(java.util.Locale.ROOT).replace("\\", "").replace("%", "").replace("_", "") + "%";
        return jdbc.query("""
                SELECT id, first_name || ' ' || last_name, job_title FROM hr_employees
                 WHERE tenant_id = ? AND deleted_at IS NULL AND status IN ('ACTIVE','ON_LEAVE')
                   AND lower(first_name || ' ' || last_name) LIKE ?
                 ORDER BY first_name, last_name LIMIT 50""",
                (rs, i) -> new EmployeeOption(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), tenantId.getValue(), like);
    }

    /** Open tasks linked to an employee who is no longer employed (suspended, terminated or removed), for reassigning or unlinking. Changes nothing. */
    @Transactional(readOnly = true)
    public List<LeaverTask> leaverTasks(TenantId tenantId) {
        return jdbc.query("""
                SELECT t.id, t.board_id, b.name, t.title, t.status, t.due_date, t.assignee_id, e.id, e.first_name || ' ' || e.last_name,
                       CASE WHEN e.deleted_at IS NOT NULL THEN 'REMOVED' ELSE e.status END
                  FROM tasks t JOIN hr_employees e ON e.id = t.employee_id AND e.tenant_id = t.tenant_id
                  LEFT JOIN task_boards b ON b.id = t.board_id AND b.tenant_id = t.tenant_id
                 WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND t.status NOT IN ('DONE','CANCELLED')
                   AND (e.deleted_at IS NOT NULL OR e.status NOT IN ('ACTIVE','ON_LEAVE'))
                 ORDER BY t.due_date NULLS LAST, t.title LIMIT 500""",
                (rs, i) -> new LeaverTask(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getDate(6) == null ? null : rs.getDate(6).toLocalDate(), rs.getObject(7, UUID.class), rs.getObject(8, UUID.class), rs.getString(9), rs.getString(10)),
                tenantId.getValue());
    }
}
