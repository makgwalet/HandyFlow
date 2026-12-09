package za.co.handyflow.platform.debtcollection.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.debtcollection.domain.model.DebtCollectionCase;
import za.co.handyflow.platform.debtcollection.domain.repository.DebtCollectionCaseRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Teams for Debt Collection case scope: create, rename, switch off, set members, put a case on a team. */
@Service
@RequiredArgsConstructor
public class CaseTeamService {

    public record Team(UUID id, String name, boolean active, List<UUID> memberIds, long caseCount) {}

    private final JdbcTemplate jdbc;
    private final DebtCollectionCaseRepository cases;
    private final CaseAuditService audit;

    @Transactional(readOnly = true)
    public List<Team> list(TenantId tenantId) {
        return jdbc.query("SELECT t.id, t.name, t.active, "
                        + "(SELECT COUNT(*) FROM debtcollection_cases c WHERE c.team_id = t.id AND c.deleted_at IS NULL) AS cases "
                        + "FROM debtcollection_teams t WHERE t.tenant_id = ? ORDER BY lower(t.name)",
                (rs, i) -> new Team(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("active"),
                        members(tenantId, rs.getObject("id", UUID.class)), rs.getLong("cases")),
                tenantId.getValue());
    }

    @Transactional
    public Team create(TenantId tenantId, String name, UUID by) {
        String p = CaseScopeRules.teamNameProblem(name);
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "TEAM_NAME");
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO debtcollection_teams (id, tenant_id, name, created_by) VALUES (?,?,?,?)",
                    id, tenantId.getValue(), name.trim(), by);
        } catch (DataIntegrityViolationException e) {
            throw new HandyFlowException("A team with that name already exists", HttpStatus.CONFLICT, "TEAM_EXISTS");
        }
        return get(tenantId, id);
    }

    @Transactional
    public Team update(TenantId tenantId, UUID id, String name, boolean active) {
        get(tenantId, id);
        String p = CaseScopeRules.teamNameProblem(name);
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "TEAM_NAME");
        try {
            jdbc.update("UPDATE debtcollection_teams SET name = ?, active = ? WHERE tenant_id = ? AND id = ?",
                    name.trim(), active, tenantId.getValue(), id);
        } catch (DataIntegrityViolationException e) {
            throw new HandyFlowException("A team with that name already exists", HttpStatus.CONFLICT, "TEAM_EXISTS");
        }
        return get(tenantId, id);
    }

    /** Replaces the member list. */
    @Transactional
    public Team setMembers(TenantId tenantId, UUID id, List<UUID> userIds) {
        get(tenantId, id);
        Set<UUID> wanted = new LinkedHashSet<>(userIds == null ? List.of() : userIds);
        jdbc.update("DELETE FROM debtcollection_team_members WHERE team_id = ? AND tenant_id = ?", id, tenantId.getValue());
        for (UUID u : wanted) {
            jdbc.update("INSERT INTO debtcollection_team_members (team_id, tenant_id, user_id) VALUES (?,?,?)",
                    id, tenantId.getValue(), u);
        }
        return get(tenantId, id);
    }

    /** Puts a case on a team, or takes it off every team when teamId is null. */
    @Transactional
    public void assignCase(TenantId tenantId, UUID caseId, UUID teamId) {
        DebtCollectionCase c = cases.findActiveById(tenantId, caseId)
                .orElseThrow(() -> new ResourceNotFoundException("DebtCollectionCase", String.valueOf(caseId)));
        String label = "no team";
        if (teamId != null) label = get(tenantId, teamId).name();
        c.setTeam(teamId);
        cases.save(c);
        audit.record(tenantId, caseId, "TEAM_SET", "team: " + label);
    }

    private Team get(TenantId tenantId, UUID id) {
        return list(tenantId).stream().filter(t -> t.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("DebtCollectionTeam", String.valueOf(id)));
    }

    private List<UUID> members(TenantId tenantId, UUID teamId) {
        return jdbc.queryForList("SELECT user_id FROM debtcollection_team_members WHERE team_id = ? AND tenant_id = ? ORDER BY added_at",
                UUID.class, teamId, tenantId.getValue());
    }
}
