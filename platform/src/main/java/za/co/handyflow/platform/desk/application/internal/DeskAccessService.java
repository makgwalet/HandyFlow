package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskComment;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.model.DeskVisibility;
import za.co.handyflow.platform.desk.domain.model.DeskVisibility.Viewer;
import za.co.handyflow.platform.desk.domain.repository.DeskCommentRepository;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.DeskAccessDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/**
 * Teams (queues) and confidential tickets. Teams decide who sees a ticket assigned to the team; a confidential ticket
 * (HR, payroll, legal, other) is hidden from everyone but the people involved, its access list, and holders of the
 * confidential permission. All changes are audited; opening or downloading from a confidential ticket is logged.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DeskAccessService {

    private final JdbcTemplate jdbc;
    private final DeskTicketRepository ticketRepo;
    private final DeskCommentRepository commentRepo;
    private final AuditTrailFacade auditTrail;

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }

    private DeskTicket visibleTicket(TenantId tenantId, UUID id) {
        DeskTicket t = ticketRepo.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", id.toString()));
        DeskAccess.requireVisible(jdbc, tenantId, t);
        return t;
    }

    private void requireActiveUsers(TenantId tenantId, Collection<UUID> ids) {
        for (UUID u : ids) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'",
                    Integer.class, u, tenantId.getValue());
            if (n == null || n == 0) throw bad("Everyone named must be an active member of this company", "DESK_USER_INVALID");
        }
    }

    private List<PersonDto> people(String sql, Object... args) {
        List<PersonDto> r = jdbc.query(sql, (rs, i) -> new PersonDto(rs.getObject(1, UUID.class), rs.getString(2)), args);
        return r == null ? List.of() : r;
    }

    // ── Teams ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TeamDto> listTeams(TenantId tenantId) {
        List<Object[]> teams = jdbc.query("SELECT id, name, active FROM desk_teams WHERE tenant_id = ? ORDER BY name",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)}, tenantId.getValue());
        List<TeamDto> out = new ArrayList<>();
        for (Object[] t : teams == null ? List.<Object[]>of() : teams) {
            out.add(new TeamDto((UUID) t[0], (String) t[1], (Boolean) t[2], people(
                    "SELECT u.id, u.first_name || ' ' || u.last_name FROM desk_team_members m JOIN users u ON u.id = m.user_id "
                            + "WHERE m.team_id = ? ORDER BY u.first_name, u.last_name", t[0])));
        }
        return out;
    }

    /** Creates a team (id null) or changes one. The member list replaces the old one. */
    @Transactional
    public TeamDto saveTeam(TenantId tenantId, UUID id, SaveTeamRequest req) {
        String name = req.name() == null ? "" : req.name().strip();
        if (name.isEmpty()) throw bad("A team needs a name", "DESK_INVALID_INPUT");
        List<UUID> members = req.memberIds() == null ? List.of() : req.memberIds().stream().distinct().toList();
        if (members.size() > 200) throw bad("A team can have at most 200 members", "DESK_INVALID_INPUT");
        requireActiveUsers(tenantId, members);
        boolean active = req.active() == null || req.active();
        UUID teamId = id;
        try {
            if (teamId == null) {
                teamId = jdbc.queryForObject("INSERT INTO desk_teams (tenant_id, name, active) VALUES (?, ?, ?) RETURNING id",
                        UUID.class, tenantId.getValue(), name, active);
            } else {
                int n = jdbc.update("UPDATE desk_teams SET name = ?, active = ? WHERE id = ? AND tenant_id = ?",
                        name, active, teamId, tenantId.getValue());
                if (n == 0) throw new ResourceNotFoundException("Team", teamId.toString());
            }
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw bad("A team with that name already exists", "DESK_TEAM_EXISTS");
        }
        jdbc.update("DELETE FROM desk_team_members WHERE team_id = ? AND tenant_id = ?", teamId, tenantId.getValue());
        for (UUID u : members) {
            jdbc.update("INSERT INTO desk_team_members (tenant_id, team_id, user_id) VALUES (?, ?, ?)", tenantId.getValue(), teamId, u);
        }
        auditTrail.record(tenantId, id == null ? "DESK_TEAM_CREATED" : "DESK_TEAM_CHANGED", "DESK_TEAM", teamId, null,
                Map.of("name", name, "active", active, "members", members.size()));
        final UUID saved = teamId;
        return listTeams(tenantId).stream().filter(t -> saved.equals(t.id())).findFirst()
                .orElseGet(() -> new TeamDto(saved, name, active, List.of()));
    }

    /** Puts a ticket in a team (or takes it out with a null team). The team's members then see it. */
    @Transactional
    public void setTicketTeam(TenantId tenantId, UUID ticketId, UUID teamId) {
        DeskTicket t = visibleTicket(tenantId, ticketId);
        String teamName = null;
        if (teamId != null) {
            List<String> r = jdbc.queryForList("SELECT name FROM desk_teams WHERE id = ? AND tenant_id = ? AND active = TRUE",
                    String.class, teamId, tenantId.getValue());
            if (r == null || r.isEmpty()) throw bad("That team does not exist or is switched off", "DESK_TEAM_INVALID");
            teamName = r.get(0);
        }
        UUID before = t.getTeamId();
        t.assignTeam(teamId);
        ticketRepo.save(t);
        commentRepo.save(DeskComment.create(t.getId(), tenantId.getValue(), "System", "SYSTEM", true,
                teamId == null ? "Removed from its team" : "Assigned to team " + teamName));
        auditTrail.record(tenantId, "DESK_TICKET_TEAM_CHANGED", "DESK_TICKET", t.getId(),
                Map.of("team", before == null ? "none" : before.toString()), Map.of("team", teamId == null ? "none" : teamId.toString()));
    }

    // ── Confidential tickets ──────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public RestrictionDto getRestriction(TenantId tenantId, UUID ticketId) {
        DeskTicket t = visibleTicket(tenantId, ticketId);
        Viewer v = DeskAccess.viewer();
        boolean can = v != null && DeskVisibility.mayChangeRestriction(v, DeskAccess.factsOf(jdbc, v, t));
        List<PersonDto> list = t.isRestricted() ? people(
                "SELECT u.id, u.first_name || ' ' || u.last_name FROM desk_ticket_access a JOIN users u ON u.id = a.user_id "
                        + "WHERE a.ticket_id = ? ORDER BY u.first_name, u.last_name", t.getId()) : List.of();
        return new RestrictionDto(t.isRestricted(), t.getRestrictionCategory(), list, can);
    }

    @Transactional
    public RestrictionDto setRestriction(TenantId tenantId, UUID ticketId, RestrictionRequest req) {
        DeskTicket t = visibleTicket(tenantId, ticketId);
        Viewer v = DeskAccess.viewer();
        if (v == null || !DeskVisibility.mayChangeRestriction(v, DeskAccess.factsOf(jdbc, v, t))) {
            throw new HandyFlowException("Only the person who raised or holds this ticket, or someone with confidential-ticket access, can change this",
                    HttpStatus.FORBIDDEN, "DESK_RESTRICTION_FORBIDDEN");
        }
        boolean was = t.isRestricted();
        List<UUID> access = req.accessUserIds() == null ? List.of() : req.accessUserIds().stream().distinct().toList();
        String category = null;
        if (req.restricted()) {
            String problem = DeskVisibility.categoryProblem(req.category());
            if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
            category = DeskVisibility.cleanCategory(req.category());
            problem = DeskVisibility.accessListProblem(access.size());
            if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
            requireActiveUsers(tenantId, access);
        }
        t.setRestriction(req.restricted(), category);
        ticketRepo.save(t);
        jdbc.update("DELETE FROM desk_ticket_access WHERE ticket_id = ? AND tenant_id = ?", t.getId(), tenantId.getValue());
        if (req.restricted()) {
            for (UUID u : access) {
                jdbc.update("INSERT INTO desk_ticket_access (tenant_id, ticket_id, user_id, added_by) VALUES (?, ?, ?, ?)",
                        tenantId.getValue(), t.getId(), u, v.userId());
            }
        }
        commentRepo.save(DeskComment.create(t.getId(), tenantId.getValue(), "System", "SYSTEM", true,
                req.restricted() ? "Marked confidential (" + category + "); " + access.size() + " other people named"
                        : "Confidential marking removed"));
        auditTrail.record(tenantId, "DESK_TICKET_RESTRICTION_CHANGED", "DESK_TICKET", t.getId(),
                Map.of("restricted", was), Map.of("restricted", req.restricted(), "category", category == null ? "" : category,
                        "accessCount", access.size()));
        return getRestriction(tenantId, ticketId);
    }

    /** Who opened or downloaded from a confidential ticket, newest first. */
    @Transactional(readOnly = true)
    public List<AccessLogEntry> accessLog(TenantId tenantId, UUID ticketId) {
        visibleTicket(tenantId, ticketId);
        Viewer v = DeskAccess.viewer();
        if (v == null || !v.confidential()) {
            throw new HandyFlowException("Only people with confidential-ticket access can read this log",
                    HttpStatus.FORBIDDEN, "DESK_RESTRICTION_FORBIDDEN");
        }
        List<AccessLogEntry> r = jdbc.query("""
                SELECT COALESCE(u.first_name || ' ' || u.last_name, 'Unknown'), l.action, l.at
                FROM desk_confidential_access_log l LEFT JOIN users u ON u.id = l.user_id
                WHERE l.tenant_id = ? AND l.ticket_id = ? ORDER BY l.at DESC LIMIT 200
                """, (rs, i) -> new AccessLogEntry(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()),
                tenantId.getValue(), ticketId);
        return r == null ? List.of() : r;
    }
}
