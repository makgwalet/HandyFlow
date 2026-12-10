package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.auditpractice.application.internal.EngagementService.Detail;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Starts next period's engagement from a finished one. Copies what carries over (client, entity, type, team, budget, the letter's wording as a
 * new draft, and unresolved management letter points as new draft points) and nothing that must be decided again (acceptance, independence, time, signed letters, history).
 */
@Service
@RequiredArgsConstructor
public class RollForwardService {

    public record Request(String name, LocalDate periodStart, LocalDate periodEnd) {}
    public record Result(Detail engagement, List<String> copied, List<String> startedFresh) {}

    private final JdbcTemplate jdbc;
    private final EngagementService engagements;
    private final CommunicationService communications;

    @Transactional
    public Result roll(TenantId t, UUID fromId, Request r, UUID by) {
        List<Object[]> src = jdbc.query("SELECT client_id, entity_id, engagement_type, status, period_end, name FROM ap_engagements WHERE tenant_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getString(6)}, t.getValue(), fromId);
        if (src.isEmpty()) throw new ResourceNotFoundException("Engagement", fromId.toString());
        Object[] s = src.get(0);
        Integer rolled = jdbc.queryForObject("SELECT COUNT(*) FROM ap_engagements WHERE tenant_id = ? AND rolled_from_id = ?", Integer.class, t.getValue(), fromId);
        String problem = RollForwardRules.rollProblem((String) s[3], rolled != null && rolled > 0);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "STATE");

        LocalDate oldEnd = (LocalDate) s[4];
        LocalDate start = r.periodStart() != null ? r.periodStart() : oldEnd.plusDays(1);
        LocalDate end = r.periodEnd() != null ? r.periodEnd() : RollForwardRules.nextYear(oldEnd);
        String p = RollForwardRules.newPeriodProblem(oldEnd, start, end);
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "INVALID");

        Detail created = engagements.create(t, new EngagementService.Create((UUID) s[0], (UUID) s[1], r.name(), (String) s[2], start, end), by);
        UUID newId = created.engagement().id();
        try {
            jdbc.update("UPDATE ap_engagements SET rolled_from_id = ? WHERE tenant_id = ? AND id = ?", fromId, t.getValue(), newId);
        } catch (DataIntegrityViolationException e) {
            throw new HandyFlowException("This engagement has already been rolled forward", HttpStatus.CONFLICT, "STATE");
        }

        List<String> copied = new ArrayList<>(), fresh = new ArrayList<>();
        // Team: people who are still active in the firm keep their place.
        int team = jdbc.update("INSERT INTO ap_engagement_team (tenant_id, engagement_id, member_id, team_role, added_by) "
                + "SELECT tm.tenant_id, ?, tm.member_id, tm.team_role, ? FROM ap_engagement_team tm JOIN ap_members m ON m.id = tm.member_id "
                + "WHERE tm.tenant_id = ? AND tm.engagement_id = ? AND tm.active AND m.active", newId, by, t.getValue(), fromId);
        if (team > 0) copied.add("Team (" + team + " " + (team == 1 ? "person" : "people") + ")");
        int budget = jdbc.update("INSERT INTO ap_engagement_budget (engagement_id, tenant_id, budget_hours, budget_fee, updated_by) "
                + "SELECT ?, tenant_id, budget_hours, budget_fee, ? FROM ap_engagement_budget WHERE tenant_id = ? AND engagement_id = ?", newId, by, t.getValue(), fromId);
        if (budget > 0) copied.add("Budget (hours and fee, to be revisited)");
        int letter = jdbc.update("INSERT INTO ap_engagement_letters (tenant_id, engagement_id, version, body, created_by) "
                + "SELECT tenant_id, ?, 1, body, ? FROM ap_engagement_letters WHERE tenant_id = ? AND engagement_id = ? ORDER BY version DESC LIMIT 1", newId, by, t.getValue(), fromId);
        if (letter > 0) copied.add("Engagement letter wording, as a new draft to be reviewed");
        // Management letter points not yet resolved come across as new draft points to review; the issued originals are untouched.
        int carried = 0;
        for (CommunicationService.Communication c : communications.list(t, fromId)) {
            if (!"ISSUED".equals(c.status())) continue;
            List<CommunicationService.Point> open = new ArrayList<>();
            for (CommunicationService.Point pt : c.points()) if (RollForwardRules.carriesForward(pt.status())) open.add(pt);
            if (open.isEmpty()) continue;
            CommunicationService.Communication draft = communications.create(t, newId,
                    new CommunicationService.CreateBody(c.kind(), RollForwardRules.carriedTitle(c.reference(), c.title()), c.addressee(), null), by);
            for (CommunicationService.Point pt : open) {
                communications.addPoint(t, newId, draft.id(), new CommunicationService.PointBody(pt.category(), pt.severity(), RollForwardRules.carriedMatter(c.reference(), pt.seq(), pt.matter()), pt.recommendation()));
                carried++;
            }
        }
        if (carried > 0) copied.add("Open management letter points (" + carried + ", as new draft points to review; the issued letters are unchanged)");
        fresh.add("Acceptance (a second person decides again)");
        fresh.add("Independence declarations (each person declares again)");
        fresh.add("Time, signed letters and history");
        return new Result(engagements.detail(t, newId), copied, fresh);
    }
}
