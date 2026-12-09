package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.bookkeeping.dto.BkAssignmentDtos.Assignment;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who works on which Bookkeeping client (audit B10). */
@Service
@RequiredArgsConstructor
public class BkAssignmentService {

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    @Transactional(readOnly = true)
    public List<Assignment> forClient(TenantId tenantId, UUID clientId) {
        return jdbc.query("""
                SELECT a.id, a.client_id, a.user_id, u.first_name || ' ' || u.last_name, a.role, a.assigned_at
                  FROM bk_client_assignments a LEFT JOIN users u ON u.id = a.user_id
                 WHERE a.tenant_id = ? AND a.client_id = ? ORDER BY a.role, u.first_name""",
                (rs, n) -> new Assignment(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                        rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()),
                tenantId.getValue(), clientId);
    }

    @Transactional
    public Assignment assign(TenantId tenantId, UUID clientId, UUID userId, String role, UUID by) {
        requireClient(tenantId, clientId);
        List<String> who = jdbc.queryForList("SELECT first_name || ' ' || last_name FROM users WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'",
                String.class, tenantId.getValue(), userId);
        if (who.isEmpty()) throw new ResourceNotFoundException("User", String.valueOf(userId));
        Long already = jdbc.queryForObject("SELECT count(*) FROM bk_client_assignments WHERE tenant_id = ? AND client_id = ? AND user_id = ? AND role = ?",
                Long.class, tenantId.getValue(), clientId, userId, role);
        String problem = BkClientAccessRules.assignProblem(role, already != null && already > 0);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "ASSIGN_REFUSED");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO bk_client_assignments (id, tenant_id, client_id, user_id, role, assigned_by) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), clientId, userId, role, by);
        trail.record(tenantId, "BK_CLIENT_ASSIGNED", "BK_CLIENT", clientId, Map.of(),
                Map.of("user", userId.toString(), "name", who.get(0), "role", role));
        return forClient(tenantId, clientId).stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow();
    }

    /** The person who registers a client is put on it as bookkeeper, so they do not lose sight of what they just made. */
    @Transactional
    public void assignCreator(TenantId tenantId, UUID clientId, UUID userId) {
        if (userId == null) return;
        jdbc.update("""
                INSERT INTO bk_client_assignments (tenant_id, client_id, user_id, role, assigned_by)
                VALUES (?, ?, ?, 'BOOKKEEPER', ?) ON CONFLICT (client_id, user_id, role) DO NOTHING""",
                tenantId.getValue(), clientId, userId, userId);
    }

    @Transactional
    public void unassign(TenantId tenantId, UUID clientId, UUID assignmentId) {
        List<Map<String, Object>> was = jdbc.queryForList("SELECT user_id, role FROM bk_client_assignments WHERE tenant_id = ? AND client_id = ? AND id = ?",
                tenantId.getValue(), clientId, assignmentId);
        if (was.isEmpty()) throw new ResourceNotFoundException("Assignment", assignmentId.toString());
        jdbc.update("DELETE FROM bk_client_assignments WHERE tenant_id = ? AND client_id = ? AND id = ?", tenantId.getValue(), clientId, assignmentId);
        trail.record(tenantId, "BK_CLIENT_UNASSIGNED", "BK_CLIENT", clientId,
                Map.of("user", String.valueOf(was.get(0).get("user_id")), "role", String.valueOf(was.get(0).get("role"))), Map.of());
    }

    private void requireClient(TenantId tenantId, UUID clientId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM bk_clients WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL",
                Long.class, tenantId.getValue(), clientId);
        if (n == null || n == 0) throw new ResourceNotFoundException("BkClient", clientId.toString());
    }
}
