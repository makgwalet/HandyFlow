package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Communications to management and to those charged with governance, with the points raised and the responses. Every query is limited to the firm. */
@Service("auditPracticeCommunicationService")
@RequiredArgsConstructor
public class CommunicationService {

    public record Event(String action, LocalDate onDate, String note, UUID by, OffsetDateTime at, String byName) {}
    public record Point(UUID id, int seq, String category, String severity, String matter, String recommendation, String status, List<Event> events) {}
    public record Communication(UUID id, String reference, String kind, String title, String addressee, String summary, String status, LocalDate issuedOn,
                                int pointsOpen, List<Point> points) {}
    public record CreateBody(String kind, String title, String addressee, String summary) {}
    public record EditBody(String title, String addressee, String summary) {}
    public record PointBody(String category, String severity, String matter, String recommendation) {}
    public record IssueBody(LocalDate issuedOn) {}
    public record EventBody(LocalDate onDate, String note) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Communication> list(TenantId t, UUID engagementId) {
        requireEngagement(t, engagementId);
        List<UUID> ids = jdbc.query("SELECT id FROM ap_communications WHERE tenant_id = ? AND engagement_id = ? ORDER BY created_at, reference", (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), engagementId);
        List<Communication> out = new java.util.ArrayList<>();
        for (UUID id : ids) out.add(one(t, engagementId, id));
        return out;
    }

    @Transactional
    public Communication create(TenantId t, UUID engagementId, CreateBody b, UUID by) {
        requireEngagement(t, engagementId);
        bad(CommunicationRules.createProblem(b.kind(), b.title(), b.addressee()));
        bad(CommunicationRules.summaryProblem(b.summary()));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-communication");
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(CAST(substring(reference from 5) AS int)), 0) + 1 FROM ap_communications WHERE tenant_id = ?", Integer.class, t.getValue());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_communications (id, tenant_id, engagement_id, reference, kind, title, addressee, summary, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, String.format("COM-%04d", next == null ? 1 : next), b.kind(), b.title().trim(), b.addressee().trim(), blank(b.summary()), by);
        return one(t, engagementId, id);
    }

    @Transactional
    public Communication edit(TenantId t, UUID engagementId, UUID id, EditBody b) {
        Communication c = one(t, engagementId, id);
        bad(CommunicationRules.draftProblem(c.status()));
        bad(CommunicationRules.createProblem(c.kind(), b.title(), b.addressee()));
        bad(CommunicationRules.summaryProblem(b.summary()));
        jdbc.update("UPDATE ap_communications SET title = ?, addressee = ?, summary = ? WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.title().trim(), b.addressee().trim(), blank(b.summary()), t.getValue(), engagementId, id);
        return one(t, engagementId, id);
    }

    @Transactional
    public List<Communication> delete(TenantId t, UUID engagementId, UUID id) {
        Communication c = one(t, engagementId, id);
        bad(CommunicationRules.draftProblem(c.status()));
        jdbc.update("DELETE FROM ap_communication_points WHERE tenant_id = ? AND communication_id = ?", t.getValue(), id);
        jdbc.update("DELETE FROM ap_communications WHERE tenant_id = ? AND engagement_id = ? AND id = ? AND status = 'DRAFT'", t.getValue(), engagementId, id);
        return list(t, engagementId);
    }

    @Transactional
    public Communication addPoint(TenantId t, UUID engagementId, UUID id, PointBody b) {
        Communication c = one(t, engagementId, id);
        bad(CommunicationRules.draftProblem(c.status()));
        bad(CommunicationRules.pointProblem(b.category(), b.severity(), b.matter(), b.recommendation()));
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_communication_points WHERE tenant_id = ? AND communication_id = ?", Integer.class, t.getValue(), id);
        jdbc.update("INSERT INTO ap_communication_points (id, tenant_id, communication_id, seq, category, severity, matter, recommendation) VALUES (?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), id, next == null ? 1 : next, b.category(), b.severity(), b.matter().trim(), blank(b.recommendation()));
        return one(t, engagementId, id);
    }

    @Transactional
    public Communication editPoint(TenantId t, UUID engagementId, UUID id, UUID pointId, PointBody b) {
        Communication c = one(t, engagementId, id);
        bad(CommunicationRules.draftProblem(c.status()));
        bad(CommunicationRules.pointProblem(b.category(), b.severity(), b.matter(), b.recommendation()));
        int n = jdbc.update("UPDATE ap_communication_points SET category = ?, severity = ?, matter = ?, recommendation = ? WHERE tenant_id = ? AND communication_id = ? AND id = ?",
                b.category(), b.severity(), b.matter().trim(), blank(b.recommendation()), t.getValue(), id, pointId);
        if (n == 0) throw new ResourceNotFoundException("Point", pointId.toString());
        return one(t, engagementId, id);
    }

    @Transactional
    public Communication removePoint(TenantId t, UUID engagementId, UUID id, UUID pointId) {
        Communication c = one(t, engagementId, id);
        bad(CommunicationRules.draftProblem(c.status()));
        int n = jdbc.update("DELETE FROM ap_communication_points WHERE tenant_id = ? AND communication_id = ? AND id = ?", t.getValue(), id, pointId);
        if (n == 0) throw new ResourceNotFoundException("Point", pointId.toString());
        return one(t, engagementId, id);
    }

    @Transactional
    public Communication issue(TenantId t, UUID engagementId, UUID id, IssueBody b, UUID by) {
        Communication c = one(t, engagementId, id);
        bad(CommunicationRules.issueProblem(c.status(), teamRole(t, engagementId, by), c.points().size(), c.summary(), b.issuedOn(), LocalDate.now()));
        jdbc.update("UPDATE ap_communications SET status = 'ISSUED', issued_on = ?, issued_by = ? WHERE tenant_id = ? AND engagement_id = ? AND id = ?", b.issuedOn(), by, t.getValue(), engagementId, id);
        return one(t, engagementId, id);
    }

    @Transactional
    public Communication event(TenantId t, UUID engagementId, UUID id, UUID pointId, String action, EventBody b, UUID by) {
        Communication c = one(t, engagementId, id);
        Point p = c.points().stream().filter(x -> x.id().equals(pointId)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Point", pointId.toString()));
        bad(CommunicationRules.eventProblem(action, c.status(), p.status(), b.note(), b.onDate(), LocalDate.now()));
        jdbc.update("INSERT INTO ap_communication_point_events (tenant_id, point_id, action, on_date, note, by_user) VALUES (?,?,?,?,?,?)", t.getValue(), pointId, action, b.onDate(), b.note().trim(), by);
        jdbc.update("UPDATE ap_communication_points SET status = ? WHERE tenant_id = ? AND communication_id = ? AND id = ?", CommunicationRules.nextStatus(action), t.getValue(), id, pointId);
        return one(t, engagementId, id);
    }

    private Communication one(TenantId t, UUID engagementId, UUID id) {
        List<Communication> r = jdbc.query("SELECT id, reference, kind, title, addressee, summary, status, issued_on FROM ap_communications WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Communication(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getObject(8, LocalDate.class), 0, List.of()), t.getValue(), engagementId, id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Communication", id.toString());
        Communication c = r.get(0);
        List<Point> points = jdbc.query("SELECT id, seq, category, severity, matter, recommendation, status FROM ap_communication_points WHERE tenant_id = ? AND communication_id = ? ORDER BY seq",
                (rs, i) -> new Point(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), events(t, rs.getObject(1, UUID.class))), t.getValue(), id);
        int open = 0;
        for (Point p : points) if (!"RESOLVED".equals(p.status())) open++;
        return new Communication(c.id(), c.reference(), c.kind(), c.title(), c.addressee(), c.summary(), c.status(), c.issuedOn(), open, points);
    }

    private List<Event> events(TenantId t, UUID pointId) {
        return jdbc.query("SELECT action, on_date, note, by_user, at, (SELECT trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')) FROM users u WHERE u.id = by_user) FROM ap_communication_point_events WHERE tenant_id = ? AND point_id = ? ORDER BY at, id",
                (rs, i) -> new Event(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getObject(5, OffsetDateTime.class), rs.getString(6)), t.getValue(), pointId);
    }

    private String teamRole(TenantId t, UUID engagementId, UUID user) {
        List<String> r = jdbc.query("SELECT et.team_role FROM ap_engagement_team et JOIN ap_members m ON m.id = et.member_id AND m.tenant_id = et.tenant_id "
                + "WHERE et.tenant_id = ? AND et.engagement_id = ? AND m.user_id = ? AND et.active AND m.active AND et.team_role IN ('PARTNER', 'MANAGER') LIMIT 1", (rs, i) -> rs.getString(1), t.getValue(), engagementId, user);
        return r.isEmpty() ? null : r.get(0);
    }

    private void requireEngagement(TenantId t, UUID engagementId) {
        List<Integer> r = jdbc.query("SELECT 1 FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> 1, t.getValue(), engagementId);
        if (r.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
