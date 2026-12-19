package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Branches: a company-named list (kept with the other labels, kind BRANCH, nothing pre-filled), one branch per client and one per person, and
 * a company switch that is off by default. With the switch on, people who are not admins and do not hold INSURANCEBROKERAGE_VIEW_ALL see only
 * the clients in their own branch (see InsBrokAccessService). Only admins change any of this. Leads are not part of branch access: they stay
 * with the person who owns them. The history keeps that a branch changed, never its name.
 */
@Service
@RequiredArgsConstructor
public class InsBrokBranchService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    /** The switch and how many clients still have no branch (with the switch on, only admins and see-all holders can see those). */
    @Transactional(readOnly = true)
    public Map<String, Object> settings(TenantId tenantId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM insbrok_clients WHERE tenant_id = ? AND deleted_at IS NULL AND branch_label_id IS NULL", Integer.class, tenantId.getValue());
        return Map.of("branchScopeOn", access.branchScopeOn(tenantId), "clientsWithoutBranch", n == null ? 0 : n);
    }

    @Transactional
    public void setSwitch(TenantId tenantId, boolean on, UUID userId) {
        boolean was = access.branchScopeOn(tenantId);
        jdbc.update("INSERT INTO insbrok_settings (tenant_id, branch_scope_on, updated_by, updated_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET branch_scope_on = EXCLUDED.branch_scope_on, updated_by = EXCLUDED.updated_by, updated_at = now()", tenantId.getValue(), on, userId);
        if (was != on) history.record(tenantId, "SETTINGS", tenantId.getValue(), "BRANCH_ACCESS", "Branch access " + (on ? "on" : "off"));
    }

    /** Client id to branch id, for the clients that have one. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> clientBranches(TenantId tenantId) {
        return jdbc.queryForList("SELECT id AS \"clientId\", branch_label_id AS \"branchLabelId\" FROM insbrok_clients WHERE tenant_id = ? AND deleted_at IS NULL AND branch_label_id IS NOT NULL LIMIT 5000", tenantId.getValue());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> userBranches(TenantId tenantId) {
        return jdbc.queryForList("SELECT user_id AS \"userId\", branch_label_id AS \"branchLabelId\" FROM insbrok_user_branches WHERE tenant_id = ? LIMIT 5000", tenantId.getValue());
    }

    /** Puts a client in a branch, or takes it out when the id is empty. Admin only. */
    @Transactional
    public void setClientBranch(TenantId tenantId, UUID clientId, UUID branchLabelId) {
        InsBrokAccessService.requireAdmin("Only an admin can change a client's branch");
        requireBranch(tenantId, branchLabelId);
        int n = jdbc.update("UPDATE insbrok_clients SET branch_label_id = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", branchLabelId, tenantId.getValue(), clientId);
        if (n == 0) throw new ResourceNotFoundException("InsBrokClient", String.valueOf(clientId));
        history.record(tenantId, "CLIENT", clientId, "BRANCH_CHANGED", branchLabelId == null ? "Branch removed" : "Branch changed");
    }

    /** Puts a person in a branch, or takes them out when the id is empty. The person must be a user of this company. Admin only. */
    @Transactional
    public void setUserBranch(TenantId tenantId, UUID userId, UUID branchLabelId) {
        InsBrokAccessService.requireAdmin("Only an admin can change a person's branch");
        requireBranch(tenantId, branchLabelId);
        Integer n = jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ?", Integer.class, userId, tenantId.getValue());
        if (n == null || n == 0) throw new IllegalArgumentException("Choose a person from your company");
        if (branchLabelId == null) {
            jdbc.update("DELETE FROM insbrok_user_branches WHERE tenant_id = ? AND user_id = ?", tenantId.getValue(), userId);
        } else {
            jdbc.update("INSERT INTO insbrok_user_branches (tenant_id, user_id, branch_label_id, updated_at) VALUES (?, ?, ?, now()) "
                    + "ON CONFLICT (tenant_id, user_id) DO UPDATE SET branch_label_id = EXCLUDED.branch_label_id, updated_at = now()", tenantId.getValue(), userId, branchLabelId);
        }
        history.record(tenantId, "SETTINGS", userId, branchLabelId == null ? "USER_BRANCH_REMOVED" : "USER_BRANCH_SET", "Person's branch " + (branchLabelId == null ? "removed" : "set"));
    }

    private void requireBranch(TenantId tenantId, UUID branchLabelId) {
        if (branchLabelId == null) return;
        Integer n = jdbc.queryForObject("SELECT count(*) FROM insbrok_client_labels WHERE tenant_id = ? AND id = ? AND kind = 'BRANCH' AND active", Integer.class, tenantId.getValue(), branchLabelId);
        if (n == null || n == 0) throw new IllegalArgumentException("Choose a branch your company has set up");
    }
}
