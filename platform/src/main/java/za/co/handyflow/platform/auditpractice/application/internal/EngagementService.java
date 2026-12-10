package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A firm's engagements: acceptance (maker-checker), team, independence declarations and the lifecycle. Every query is limited to the firm. */
@Service("auditPracticeEngagementService")
@RequiredArgsConstructor
public class EngagementService {

    public record Summary(UUID id, String reference, String name, UUID clientId, String clientName, UUID entityId, String entityName,
                          String type, LocalDate periodStart, LocalDate periodEnd, String status) {}
    public record Acceptance(boolean integrityOk, boolean competenceOk, boolean resourcesOk, boolean conflictsOk, String riskRating, String notes,
                             String status, UUID requestedBy, UUID decidedBy, String decisionNote) {}
    public record TeamRow(UUID id, UUID memberId, UUID userId, String userName, String firmRole, String teamRole, boolean active,
                          String independence, String threat, String resolution) {}
    public record HistoryRow(String fromStatus, String toStatus, UUID changedBy, String note, OffsetDateTime changedAt, String changedByName) {}
    public record Detail(Summary engagement, Acceptance acceptance, List<TeamRow> team, List<HistoryRow> history, List<String> startBlockers) {}
    public record Create(UUID clientId, UUID entityId, String name, String type, LocalDate periodStart, LocalDate periodEnd) {}
    public record AcceptanceRequest(Boolean integrityOk, Boolean competenceOk, Boolean resourcesOk, Boolean conflictsOk, String riskRating, String notes) {}

    private final JdbcTemplate jdbc;

    // ---- list and read ----

    private static final String SUMMARY_SQL = "SELECT e.id, e.reference, e.name, e.client_id, c.name, e.entity_id, en.name, e.engagement_type, e.period_start, e.period_end, e.status "
            + "FROM ap_engagements e JOIN ap_clients c ON c.id = e.client_id LEFT JOIN ap_client_entities en ON en.id = e.entity_id ";

    private static Summary summary(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Summary(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getObject(6, UUID.class),
                rs.getString(7), rs.getString(8), rs.getObject(9, LocalDate.class), rs.getObject(10, LocalDate.class), rs.getString(11));
    }

    @Transactional(readOnly = true)
    public List<Summary> list(TenantId t) {
        return jdbc.query(SUMMARY_SQL + "WHERE e.tenant_id = ? ORDER BY e.created_at DESC", (rs, i) -> summary(rs), t.getValue());
    }

    @Transactional(readOnly = true)
    public Detail detail(TenantId t, UUID id) {
        Summary s = find(t, id);
        List<Acceptance> acc = jdbc.query("SELECT integrity_ok, competence_ok, resources_ok, conflicts_ok, risk_rating, notes, status, requested_by, decided_by, decision_note "
                        + "FROM ap_engagement_acceptance WHERE tenant_id = ? AND engagement_id = ?",
                (rs, i) -> new Acceptance(rs.getBoolean(1), rs.getBoolean(2), rs.getBoolean(3), rs.getBoolean(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getObject(8, UUID.class), rs.getObject(9, UUID.class), rs.getString(10)), t.getValue(), id);
        List<TeamRow> team = team(t, id);
        List<HistoryRow> history = jdbc.query("SELECT from_status, to_status, changed_by, note, changed_at, (SELECT trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')) FROM users u WHERE u.id = changed_by) FROM ap_engagement_history WHERE tenant_id = ? AND engagement_id = ? ORDER BY changed_at, id",
                (rs, i) -> new HistoryRow(rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, OffsetDateTime.class), rs.getString(6)), t.getValue(), id);
        return new Detail(s, acc.isEmpty() ? null : acc.get(0), team, history, startBlockers(team));
    }

    private Summary find(TenantId t, UUID id) {
        List<Summary> r = jdbc.query(SUMMARY_SQL + "WHERE e.tenant_id = ? AND e.id = ?", (rs, i) -> summary(rs), t.getValue(), id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Engagement", id.toString());
        return r.get(0);
    }

    private List<TeamRow> team(TenantId t, UUID id) {
        return jdbc.query("SELECT tm.id, m.id, m.user_id, trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), m.role, tm.team_role, tm.active, "
                        + "i.status, i.threat_description, i.resolution FROM ap_engagement_team tm JOIN ap_members m ON m.id = tm.member_id "
                        + "LEFT JOIN users u ON u.id = m.user_id LEFT JOIN ap_independence i ON i.engagement_id = tm.engagement_id AND i.user_id = m.user_id "
                        + "WHERE tm.tenant_id = ? AND tm.engagement_id = ? ORDER BY tm.added_at",
                (rs, i) -> new TeamRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getBoolean(7), rs.getString(8), rs.getString(9), rs.getString(10)), t.getValue(), id);
    }

    private static List<String> startBlockers(List<TeamRow> team) {
        List<String> roles = new ArrayList<>();
        Map<String, String> ind = new LinkedHashMap<>();
        for (TeamRow r : team) {
            if (!r.active()) continue;
            roles.add(r.teamRole());
            String state = r.independence() == null ? "NOT_DECLARED" : EngagementRules.cleared(r.independence(), r.resolution()) ? "CLEARED" : "OPEN_THREAT";
            ind.put(r.userName().isBlank() ? "A team member" : r.userName(), state);
        }
        return EngagementRules.startBlockers(roles, ind);
    }

    // ---- create ----

    @Transactional
    public Detail create(TenantId t, Create c, UUID by) {
        bad(AuditPracticeRules.nameProblem("engagement", c.name(), 200));
        bad(EngagementRules.typeProblem(c.type()));
        bad(EngagementRules.periodProblem(c.periodStart(), c.periodEnd()));
        if (c.clientId() == null || count("SELECT COUNT(*) FROM ap_clients WHERE tenant_id = ? AND id = ?", t.getValue(), c.clientId()) == 0)
            throw new ResourceNotFoundException("AuditClient", String.valueOf(c.clientId()));
        if (c.entityId() != null && count("SELECT COUNT(*) FROM ap_client_entities WHERE tenant_id = ? AND id = ? AND client_id = ?", t.getValue(), c.entityId(), c.clientId()) == 0)
            throw new HandyFlowException("That entity does not belong to the client", HttpStatus.BAD_REQUEST, "ENTITY");
        // One number series per firm; the lock makes two people creating at once take different numbers.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-engagement");
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(CAST(substring(reference from 5) AS int)), 0) + 1 FROM ap_engagements WHERE tenant_id = ?", Integer.class, t.getValue());
        String ref = String.format("ENG-%04d", next == null ? 1 : next);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_engagements (id, tenant_id, reference, client_id, entity_id, name, engagement_type, period_start, period_end, created_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), ref, c.clientId(), c.entityId(), c.name().trim(), c.type(), c.periodStart(), c.periodEnd(), by);
        history(t, id, null, EngagementRules.PROPOSAL, by, null);
        return detail(t, id);
    }

    // ---- acceptance (maker-checker) ----

    @Transactional
    public Detail submitAcceptance(TenantId t, UUID id, AcceptanceRequest a, UUID by) {
        Summary s = find(t, id);
        if (!EngagementRules.PROPOSAL.equals(s.status())) throw conflict("Acceptance can only be requested while the engagement is a proposal");
        bad(EngagementRules.acceptanceSubmitProblem(a.integrityOk(), a.competenceOk(), a.resourcesOk(), a.conflictsOk(), a.riskRating(), a.notes()));
        jdbc.update("INSERT INTO ap_engagement_acceptance (tenant_id, engagement_id, integrity_ok, competence_ok, resources_ok, conflicts_ok, risk_rating, notes, requested_by) VALUES (?,?,?,?,?,?,?,?,?)",
                t.getValue(), id, a.integrityOk(), a.competenceOk(), a.resourcesOk(), a.conflictsOk(), a.riskRating(), blank(a.notes()), by);
        move(t, id, s.status(), EngagementRules.ACCEPTANCE_PENDING, by, null);
        return detail(t, id);
    }

    @Transactional
    public Detail decideAcceptance(TenantId t, UUID id, boolean approve, String note, UUID by) {
        Summary s = find(t, id);
        if (!EngagementRules.ACCEPTANCE_PENDING.equals(s.status())) throw conflict("There is no acceptance waiting for a decision");
        Detail d = detail(t, id);
        Acceptance a = d.acceptance();
        bad(EngagementRules.approverProblem(a.requestedBy(), by, firmRoles(t, by)));
        if (approve) bad(EngagementRules.approvalProblem(a.integrityOk(), a.competenceOk(), a.resourcesOk(), a.conflictsOk()));
        else if (note == null || note.isBlank()) throw new HandyFlowException("Say why the engagement is declined", HttpStatus.BAD_REQUEST, "NOTE");
        jdbc.update("UPDATE ap_engagement_acceptance SET status = ?, decided_by = ?, decided_at = now(), decision_note = ? WHERE tenant_id = ? AND engagement_id = ?",
                approve ? "APPROVED" : "DECLINED", by, blank(note), t.getValue(), id);
        move(t, id, s.status(), approve ? EngagementRules.ACCEPTED : EngagementRules.DECLINED, by, blank(note));
        return detail(t, id);
    }

    // ---- team and independence ----

    @Transactional
    public Detail addTeamMember(TenantId t, UUID id, UUID memberId, String teamRole, UUID by) {
        Summary s = find(t, id);
        if (EngagementRules.DECLINED.equals(s.status()) || EngagementRules.ARCHIVED.equals(s.status()) || EngagementRules.COMPLETED.equals(s.status()))
            throw conflict("The team of a " + s.status().toLowerCase() + " engagement cannot change");
        List<String> firmRole = jdbc.query("SELECT role FROM ap_members WHERE tenant_id = ? AND id = ? AND active", (rs, i) -> rs.getString(1), t.getValue(), memberId);
        if (firmRole.isEmpty()) throw new ResourceNotFoundException("Member", String.valueOf(memberId));
        bad(EngagementRules.teamRoleProblem(teamRole, firmRole.get(0)));
        try {
            jdbc.update("INSERT INTO ap_engagement_team (tenant_id, engagement_id, member_id, team_role, added_by) VALUES (?,?,?,?,?)", t.getValue(), id, memberId, teamRole, by);
        } catch (DataIntegrityViolationException e) {
            // Already on the team (maybe removed earlier): bring them back in the requested place.
            jdbc.update("UPDATE ap_engagement_team SET team_role = ?, active = TRUE WHERE tenant_id = ? AND engagement_id = ? AND member_id = ?", teamRole, t.getValue(), id, memberId);
        }
        return detail(t, id);
    }

    @Transactional
    public Detail removeTeamMember(TenantId t, UUID id, UUID teamRowId) {
        Summary s = find(t, id);
        if (EngagementRules.DECLINED.equals(s.status()) || EngagementRules.ARCHIVED.equals(s.status()) || EngagementRules.COMPLETED.equals(s.status()))
            throw conflict("The team of a " + s.status().toLowerCase() + " engagement cannot change");
        int n = jdbc.update("UPDATE ap_engagement_team SET active = FALSE WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), id, teamRowId);
        if (n == 0) throw new ResourceNotFoundException("TeamMember", teamRowId.toString());
        return detail(t, id);
    }

    /** A person declares their own independence for this engagement. They must be on the active team. */
    @Transactional
    public Detail declareIndependence(TenantId t, UUID id, String status, String threat, UUID user) {
        find(t, id);
        bad(EngagementRules.independenceDeclareProblem(status, threat));
        if (count("SELECT COUNT(*) FROM ap_engagement_team tm JOIN ap_members m ON m.id = tm.member_id WHERE tm.tenant_id = ? AND tm.engagement_id = ? AND tm.active AND m.user_id = ?",
                t.getValue(), id, user) == 0) throw new HandyFlowException("Only people on the engagement team declare independence for it", HttpStatus.FORBIDDEN, "NOT_ON_TEAM");
        // A new declaration replaces the old one and clears any earlier resolution.
        jdbc.update("INSERT INTO ap_independence (tenant_id, engagement_id, user_id, status, threat_description) VALUES (?,?,?,?,?) "
                        + "ON CONFLICT (engagement_id, user_id) DO UPDATE SET status = EXCLUDED.status, threat_description = EXCLUDED.threat_description, safeguards = NULL, "
                        + "resolution = NULL, resolved_by = NULL, resolved_at = NULL, declared_at = now()",
                t.getValue(), id, user, status, "THREAT".equals(status) ? threat.trim() : null);
        return detail(t, id);
    }

    @Transactional
    public Detail resolveIndependence(TenantId t, UUID id, UUID teamRowId, String resolution, String safeguards, UUID by) {
        find(t, id);
        bad(EngagementRules.independenceResolveProblem(resolution, safeguards));
        List<UUID> users = jdbc.query("SELECT m.user_id FROM ap_engagement_team tm JOIN ap_members m ON m.id = tm.member_id WHERE tm.tenant_id = ? AND tm.engagement_id = ? AND tm.id = ?",
                (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), id, teamRowId);
        if (users.isEmpty()) throw new ResourceNotFoundException("TeamMember", teamRowId.toString());
        UUID subject = users.get(0);
        bad(EngagementRules.approverProblem(subject, by, firmRoles(t, by)));   // nobody resolves their own threat
        int n = jdbc.update("UPDATE ap_independence SET resolution = ?, safeguards = ?, resolved_by = ?, resolved_at = now() WHERE tenant_id = ? AND engagement_id = ? AND user_id = ? AND status = 'THREAT'",
                resolution, blank(safeguards), by, t.getValue(), id, subject);
        if (n == 0) throw conflict("That person has no independence threat to resolve");
        if ("REMOVE_FROM_TEAM".equals(resolution)) jdbc.update("UPDATE ap_engagement_team SET active = FALSE WHERE tenant_id = ? AND id = ?", t.getValue(), teamRowId);
        return detail(t, id);
    }

    // ---- lifecycle ----

    @Transactional
    public Detail changeStatus(TenantId t, UUID id, String to, String note, UUID by) {
        Summary s = find(t, id);
        bad(EngagementRules.manualMoveProblem(s.status(), to));
        if (EngagementRules.PLANNING.equals(to)) {
            List<String> blockers = startBlockers(team(t, id));
            if (!blockers.isEmpty()) throw conflict("Planning cannot start yet: " + String.join("; ", blockers));
        }
        move(t, id, s.status(), to, by, blank(note));
        return detail(t, id);
    }

    // ---- helpers ----

    private void move(TenantId t, UUID id, String from, String to, UUID by, String note) {
        jdbc.update("UPDATE ap_engagements SET status = ? WHERE tenant_id = ? AND id = ?", to, t.getValue(), id);
        history(t, id, from, to, by, note);
    }

    private void history(TenantId t, UUID id, String from, String to, UUID by, String note) {
        jdbc.update("INSERT INTO ap_engagement_history (tenant_id, engagement_id, from_status, to_status, changed_by, note) VALUES (?,?,?,?,?,?)", t.getValue(), id, from, to, by, note);
    }

    private List<String> firmRoles(TenantId t, UUID user) {
        return jdbc.query("SELECT role FROM ap_members WHERE tenant_id = ? AND user_id = ? AND active", (rs, i) -> rs.getString(1), t.getValue(), user);
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }

    private static HandyFlowException conflict(String message) {
        return new HandyFlowException(message, HttpStatus.CONFLICT, "STATE");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
