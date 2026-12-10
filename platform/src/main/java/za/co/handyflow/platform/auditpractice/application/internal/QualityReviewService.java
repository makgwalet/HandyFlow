package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The engagement quality review: points between the quality reviewer and the team, then the reviewer's sign-off. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class QualityReviewService {

    public record Point(UUID id, String ref, String point, String status, String response) {}
    public record Signoff(String scopeNote, OffsetDateTime signedAt) {}
    public record Overview(boolean hasReviewer, boolean isReviewer, List<Point> points, Signoff signoff) {}
    public record Body(String text) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId, UUID me) {
        status(t, engagementId);
        List<Point> pts = jdbc.query("SELECT id, seq, point, status, response FROM ap_eqr_points WHERE tenant_id = ? AND engagement_id = ? ORDER BY seq",
                (rs, i) -> new Point(rs.getObject(1, UUID.class), String.format("EQR-%02d", rs.getInt(2)), rs.getString(3), rs.getString(4), rs.getString(5)), t.getValue(), engagementId);
        List<Signoff> s = jdbc.query("SELECT scope_note, signed_at FROM ap_eqr_signoffs WHERE tenant_id = ? AND engagement_id = ?",
                (rs, i) -> new Signoff(rs.getString(1), rs.getObject(2, OffsetDateTime.class)), t.getValue(), engagementId);
        return new Overview(!reviewers(t, engagementId).isEmpty(), isReviewer(t, engagementId, me), pts, s.isEmpty() ? null : s.get(0));
    }

    @Transactional
    public Overview raise(TenantId t, UUID engagementId, String point, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(QualityReviewRules.raiseProblem(isReviewer(t, engagementId, by), signedOff(t, engagementId), point));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-eqr:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_eqr_points WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        jdbc.update("INSERT INTO ap_eqr_points (tenant_id, engagement_id, seq, point, raised_by) VALUES (?,?,?,?,?)", t.getValue(), engagementId, next, point.trim(), by);
        return overview(t, engagementId, by);
    }

    @Transactional
    public Overview answer(TenantId t, UUID engagementId, UUID pid, String response, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Point p = point(t, engagementId, pid);
        bad(QualityReviewRules.answerProblem(isReviewer(t, engagementId, by), signedOff(t, engagementId), p.status(), response));
        jdbc.update("UPDATE ap_eqr_points SET status = 'ANSWERED', response = ?, responded_by = ?, responded_at = now() WHERE tenant_id = ? AND id = ?", response.trim(), by, t.getValue(), pid);
        return overview(t, engagementId, by);
    }

    @Transactional
    public Overview clear(TenantId t, UUID engagementId, UUID pid, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Point p = point(t, engagementId, pid);
        bad(QualityReviewRules.clearProblem(isReviewer(t, engagementId, by), signedOff(t, engagementId), p.status()));
        jdbc.update("UPDATE ap_eqr_points SET status = 'CLEARED', cleared_by = ?, cleared_at = now() WHERE tenant_id = ? AND id = ?", by, t.getValue(), pid);
        return overview(t, engagementId, by);
    }

    /** Sends an answered point back to the team; the earlier response is replaced by the next one. */
    @Transactional
    public Overview sendBack(TenantId t, UUID engagementId, UUID pid, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Point p = point(t, engagementId, pid);
        bad(QualityReviewRules.reopenProblem(isReviewer(t, engagementId, by), signedOff(t, engagementId), p.status()));
        jdbc.update("UPDATE ap_eqr_points SET status = 'OPEN', response = NULL, responded_by = NULL, responded_at = NULL WHERE tenant_id = ? AND id = ?", t.getValue(), pid);
        return overview(t, engagementId, by);
    }

    @Transactional
    public Overview signOff(TenantId t, UUID engagementId, String scopeNote, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Integer notCleared = jdbc.queryForObject("SELECT count(*) FROM ap_eqr_points WHERE tenant_id = ? AND engagement_id = ? AND status <> 'CLEARED'", Integer.class, t.getValue(), engagementId);
        bad(QualityReviewRules.signoffProblem(isReviewer(t, engagementId, by), signedOff(t, engagementId), notCleared == null ? 0 : notCleared, scopeNote));
        jdbc.update("INSERT INTO ap_eqr_signoffs (engagement_id, tenant_id, reviewer, scope_note) VALUES (?,?,?,?)", engagementId, t.getValue(), by, scopeNote.trim());
        return overview(t, engagementId, by);
    }

    private Point point(TenantId t, UUID engagementId, UUID pid) {
        return overview(t, engagementId, null).points().stream().filter(x -> x.id().equals(pid)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Quality review point", pid.toString()));
    }

    private List<UUID> reviewers(TenantId t, UUID engagementId) {
        return jdbc.query("SELECT m.user_id FROM ap_engagement_team et JOIN ap_members m ON m.id = et.member_id AND m.tenant_id = et.tenant_id "
                        + "WHERE et.tenant_id = ? AND et.engagement_id = ? AND et.team_role = 'QUALITY_REVIEWER' AND et.active AND m.active",
                (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), engagementId);
    }

    private boolean isReviewer(TenantId t, UUID engagementId, UUID user) { return user != null && reviewers(t, engagementId).contains(user); }

    private boolean signedOff(TenantId t, UUID engagementId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_eqr_signoffs WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        return n != null && n > 0;
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
