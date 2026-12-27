package za.co.handyflow.platform.identity.access;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.WorkerMemberships;
import za.co.handyflow.platform.identity.application.internal.AccessAuditService;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WorkerMembershipsImpl implements WorkerMemberships {

    /** RFC 2606: nothing can ever be delivered there. */
    public static final String NO_ADDRESS = "@worker.invalid";

    private final JdbcTemplate jdbc;
    private final RoleAssignments roles;
    private final MembershipRights rights;
    private final AccessAuditService audit;

    @Override
    @Transactional
    public UUID create(TenantId tenant, String firstName, String lastName, String phone, String jobTitle, Instant endsAt) {
        UUID id = UUID.randomUUID();
        // "!" is the hash of no password.
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, phone, job_title, status, member_type, ends_at, ended_reason) VALUES (?, ?, ?, '!', ?, ?, ?, ?, 'ACTIVE', 'WORKER', ?, ?)",
                id, tenant.getValue(), "worker-" + id + NO_ADDRESS, firstName, lastName, phone, jobTitle, endsAt == null ? null : Timestamp.from(endsAt), endsAt == null ? null : "End of the assignment");
        return id;
    }

    @Override
    @Transactional(readOnly = true)
    public State of(UUID membership) {
        MembershipRights.Now now = rights.of(membership);
        return jdbc.query("SELECT tenant_id, first_name, last_name, member_type, ends_at FROM users WHERE id = ?", (rs, i) -> {
            Timestamp e = rs.getTimestamp(5);
            return new State(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), "WORKER".equals(rs.getString(4)), now.active(), e == null ? null : e.toInstant(), now.permissions(), now.version(), now.readAt());
        }, membership).stream().findFirst().orElse(null);
    }

    @Override
    @Transactional
    public void giveApp(TenantId tenant, UUID by, UUID membership, AppRole app, List<UUID> unitIds, Instant until, String reason) {
        UUID role = role(tenant, app);
        if (held(tenant, membership, role) == null) roles.give(tenant, by, membership, new RoleAssignments.Give(role, reason, null, until, null, unitIds));
    }

    @Override
    @Transactional
    public void takeApp(TenantId tenant, UUID by, UUID membership, String app, String reason) {
        for (UUID role : jdbc.queryForList("SELECT id FROM roles WHERE tenant_id = ? AND system_key = ?", UUID.class, tenant.getValue(), key(app))) {
            UUID held = held(tenant, membership, role);
            if (held != null) roles.take(tenant, by, membership, held, reason);
        }
    }

    @Override
    public void record(TenantId tenant, UUID actor, String actorName, String action, String targetType, UUID targetId, String label, Map<String, ?> facts) {
        audit.recordAs(tenant, actor, actorName, action, targetType, targetId, label, null, facts);
    }

    private UUID held(TenantId tenant, UUID membership, UUID role) {
        return roles.of(tenant, membership).stream().filter(a -> a.roleId().equals(role) && (a.state() == RoleAssignments.State.LIVE || a.state() == RoleAssignments.State.PLANNED)).map(RoleAssignments.Assignment::id).findFirst().orElse(null);
    }

    private static String key(String app) { return "APP:" + app; }

    /** Two people may add the first worker at the same moment; the unique index decides and both get the same role. */
    private UUID role(TenantId tenant, AppRole app) {
        jdbc.update("INSERT INTO roles (tenant_id, name, description, system_key, module_key) SELECT ?, ?, ?, ?, ? WHERE NOT EXISTS (SELECT 1 FROM roles WHERE tenant_id = ? AND system_key = ?) ON CONFLICT DO NOTHING",
                tenant.getValue(), app.name().toUpperCase(java.util.Locale.ROOT) + " (APP)", "What the " + app.name() + " app needs. Given to a worker with the app", key(app.app()), app.moduleKey(), tenant.getValue(), key(app.app()));
        UUID id = jdbc.queryForList("SELECT id FROM roles WHERE tenant_id = ? AND system_key = ?", UUID.class, tenant.getValue(), key(app.app())).stream().findFirst()
                .orElseThrow(() -> RoleAssignments.refuse(HttpStatus.CONFLICT, "ROLE_NAME_TAKEN", "Your company has a role called " + app.name().toUpperCase(java.util.Locale.ROOT) + " (APP). Rename it first."));
        for (String p : app.permissions())
            jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, p.id FROM permissions p WHERE p.name = ? AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = ? AND x.permission_id = p.id)", id, p, id);
        return id;
    }
}
