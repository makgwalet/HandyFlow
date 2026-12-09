package za.co.handyflow.platform.debtcollection.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Team scope for Debt Collection cases. People with DEBTCOLLECTION_ALL_TEAMS see every case; everyone else sees cases with
 * no team, cases of their teams, and cases assigned to them. Used by a request filter for URLs naming a case and by the
 * case list/count/export. Other URLs (write-off, settlement and payment-plan records by their own id, My Work, pending
 * lists, dashboard, reports) are not scoped yet.
 */
@Service
@RequiredArgsConstructor
public class CaseScopeService {

    public static final String ALL_TEAMS = "DEBTCOLLECTION_ALL_TEAMS";

    private final JdbcTemplate jdbc;

    public boolean seesAll() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> ALL_TEAMS.equals(g.getAuthority()));
    }

    public Set<UUID> myTeams(TenantId tenantId, UUID userId) {
        if (userId == null) return Set.of();
        return new HashSet<>(jdbc.queryForList(
                "SELECT m.team_id FROM debtcollection_team_members m JOIN debtcollection_teams t ON t.id = m.team_id "
                        + "WHERE m.tenant_id = ? AND m.user_id = ? AND t.active", UUID.class, tenantId.getValue(), userId));
    }

    /** Throws unless the signed-in person may work with this case. Unknown cases pass through to a 404. */
    public void require(TenantId tenantId, UUID caseId) {
        if (seesAll()) return;
        List<Map<String, Object>> r = jdbc.queryForList(
                "SELECT team_id, assigned_to_user_id FROM debtcollection_cases WHERE tenant_id = ? AND id = ?",
                tenantId.getValue(), caseId);
        if (r.isEmpty() || r.get(0).get("team_id") == null) return;
        UUID user = currentUser();
        if (!CaseScopeRules.canAccess(false, myTeams(tenantId, user), user, (UUID) r.get(0).get("team_id"),
                (UUID) r.get(0).get("assigned_to_user_id"))) {
            throw new HandyFlowException(CaseScopeRules.denied(), HttpStatus.FORBIDDEN, "CASE_TEAM_SCOPE");
        }
    }

    /** For a URL naming a record (a write-off request, a promise ...): check the case it belongs to. Unknown records pass through to a 404. */
    public void requireForRecord(TenantId tenantId, String resource, UUID recordId) {
        if (seesAll()) return;
        String table = CaseScopeRules.RESOURCE_TABLES.get(resource);
        if (table == null) return;
        List<UUID> r = jdbc.queryForList("SELECT case_id FROM " + table + " WHERE tenant_id = ? AND id = ?",
                UUID.class, tenantId.getValue(), recordId);
        if (!r.isEmpty()) require(tenantId, r.get(0));
    }

    /** Teams the person is limited to, or null when they see every case. */
    public Set<UUID> limitedTeams(TenantId tenantId) {
        return seesAll() ? null : myTeams(tenantId, currentUser());
    }

    public UUID currentUser() {
        try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; }
    }
}
