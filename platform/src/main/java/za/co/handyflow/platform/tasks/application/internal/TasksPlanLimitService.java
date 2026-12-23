package za.co.handyflow.platform.tasks.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.tasks.domain.rules.TasksPlanLimitRules;

import java.util.List;
import java.util.UUID;

/** The Tasks plan limit: counts the people with open tasks, shows where the company stands, and refuses a new person only under ENFORCE. */
@Service
@RequiredArgsConstructor
public class TasksPlanLimitService {

    private final JdbcTemplate jdbc;

    public record View(String enforcement, Integer userLimit, long used, String status) {}
    public record Setting(String enforcement, Integer userLimit) {}

    @Transactional(readOnly = true)
    public View view(TenantId tenantId) {
        Setting s = setting(tenantId.getValue());
        long used = used(tenantId.getValue());
        return new View(s.enforcement(), s.userLimit(), used, TasksPlanLimitRules.status(used, s.userLimit()));
    }

    /** The active users who are the assignee of at least one open task of this company. */
    long used(UUID tenant) {
        Long n = jdbc.queryForObject("""
                SELECT count(DISTINCT t.assignee_id) FROM tasks t JOIN users u ON u.id = t.assignee_id AND u.tenant_id = t.tenant_id
                 WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND t.assignee_id IS NOT NULL AND t.status NOT IN ('DONE','CANCELLED')
                   AND u.status = 'ACTIVE'""", Long.class, tenant);
        return n == null ? 0 : n;
    }

    private boolean counted(UUID tenant, UUID userId) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM tasks t WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND t.assignee_id = ? AND t.status NOT IN ('DONE','CANCELLED')""",
                Integer.class, tenant, userId);
        return n != null && n > 0;
    }

    private Setting setting(UUID tenant) {
        List<Setting> r = jdbc.query("SELECT enforcement, user_limit FROM tasks_plan_limits WHERE tenant_id = ?",
                (rs, i) -> new Setting(rs.getString(1), (Integer) rs.getObject(2)), tenant);
        return r.isEmpty() ? new Setting("OFF", null) : r.get(0);
    }

    /** Called before a task is given to a user. Throws only under ENFORCE, for a person not already counted, at the limit. */
    @Transactional(readOnly = true)
    public void checkAssign(TenantId tenantId, UUID assigneeId) {
        if (assigneeId == null) return;
        Setting s = setting(tenantId.getValue());
        TasksPlanLimitRules.Mode mode = TasksPlanLimitRules.parse(s.enforcement());
        if (mode != TasksPlanLimitRules.Mode.ENFORCE || s.userLimit() == null) return;
        String why = TasksPlanLimitRules.refusal(mode, counted(tenantId.getValue(), assigneeId), used(tenantId.getValue()), s.userLimit());
        if (why != null) throw new HandyFlowException(why, HttpStatus.CONFLICT, "TASKS_PLAN_LIMIT");
    }

    /** A platform administrator sets a company's enforcement and number. The number is from the commercial catalogue; none is built in. */
    @Transactional
    public View set(TenantId tenantId, String enforcement, Integer userLimit, UUID actor) {
        TasksPlanLimitRules.Mode mode;
        try { mode = TasksPlanLimitRules.parse(enforcement); }
        catch (IllegalArgumentException e) { throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "INVALID_PLAN_LIMIT"); }
        String bad = TasksPlanLimitRules.limitProblem(userLimit);
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "INVALID_PLAN_LIMIT");
        jdbc.update("""
                INSERT INTO tasks_plan_limits (tenant_id, enforcement, user_limit, updated_by, updated_at) VALUES (?, ?, ?, ?, NOW())
                ON CONFLICT (tenant_id) DO UPDATE SET enforcement = EXCLUDED.enforcement, user_limit = EXCLUDED.user_limit, updated_by = EXCLUDED.updated_by, updated_at = NOW()""",
                tenantId.getValue(), mode.name(), userLimit, actor);
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, ?, ?::jsonb)",
                tenantId.getValue(), actor, "TASKS_PLAN_LIMIT_SET", "TENANT", tenantId.getValue(),
                "{\"enforcement\":\"" + mode.name() + "\",\"userLimit\":" + (userLimit == null ? "null" : userLimit.toString()) + "}");
        return view(tenantId);
    }
}
