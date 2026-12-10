package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The firm's report on an engagement: versions, partner approval and issue, with a plain count of what is still open elsewhere on the file. Every query is limited to the firm. */
@Service("auditPracticeReportService")
@RequiredArgsConstructor
public class ReportService {

    public record Report(UUID id, int version, String body, String status, LocalDate reportDate, LocalDate issuedOn) {}
    public record Readiness(int workpapersNotLocked, int reviewNotesNotCleared, int misstatementsUnresolved, int misstatementsUncorrected, int checklistItemsOpen,
                            int qualityPointsNotCleared, boolean qualityReviewSignedOff, String representationStatus) {}
    public record Overview(List<Report> reports, Readiness readiness) {}
    public record Body(String body) {}
    public record ApproveBody(LocalDate reportDate) {}
    public record IssueBody(LocalDate issuedOn) {}
    public record ReasonBody(String reason) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        status(t, engagementId);
        List<Report> reports = jdbc.query("SELECT id, version, body, status, report_date, issued_on FROM ap_reports WHERE tenant_id = ? AND engagement_id = ? ORDER BY version DESC",
                (rs, i) -> new Report(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class)), t.getValue(), engagementId);
        List<String> rep = jdbc.query("SELECT status FROM ap_representations WHERE tenant_id = ? AND engagement_id = ? AND status <> 'SUPERSEDED' ORDER BY version DESC LIMIT 1", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        Readiness r = new Readiness(
                n("SELECT count(*) FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ? AND status <> 'LOCKED'", t.getValue(), engagementId),
                n("SELECT count(*) FROM ap_review_notes n JOIN ap_workpapers w ON w.id = n.workpaper_id AND w.tenant_id = n.tenant_id WHERE n.tenant_id = ? AND w.engagement_id = ? AND n.status <> 'CLEARED'", t.getValue(), engagementId),
                n("SELECT count(*) FROM ap_misstatements WHERE tenant_id = ? AND engagement_id = ? AND status = 'IDENTIFIED'", t.getValue(), engagementId),
                n("SELECT count(*) FROM ap_misstatements WHERE tenant_id = ? AND engagement_id = ? AND status = 'UNADJUSTED'", t.getValue(), engagementId),
                n("SELECT count(*) FROM ap_check_items WHERE tenant_id = ? AND engagement_id = ? AND status = 'OPEN'", t.getValue(), engagementId),
                n("SELECT count(*) FROM ap_eqr_points WHERE tenant_id = ? AND engagement_id = ? AND status <> 'CLEARED'", t.getValue(), engagementId),
                n("SELECT count(*) FROM ap_eqr_signoffs WHERE tenant_id = ? AND engagement_id = ?", t.getValue(), engagementId) > 0,
                rep.isEmpty() ? null : rep.get(0));
        return new Overview(reports, r);
    }

    @Transactional
    public Overview create(TenantId t, UUID engagementId, String body, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ReportRules.bodyProblem(body));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-report:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM ap_reports WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        try {
            jdbc.update("INSERT INTO ap_reports (tenant_id, engagement_id, version, body, created_by) VALUES (?,?,?,?,?)", t.getValue(), engagementId, next, body.trim(), by);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("A report is already in progress; issue it or remove the draft first", HttpStatus.CONFLICT, "CONFLICT");
        }
        return overview(t, engagementId);
    }

    @Transactional
    public Overview edit(TenantId t, UUID engagementId, UUID id, String body) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ReportRules.editProblem((String) one(t, engagementId, id)[0]));
        bad(ReportRules.bodyProblem(body));
        jdbc.update("UPDATE ap_reports SET body = ? WHERE tenant_id = ? AND id = ?", body.trim(), t.getValue(), id);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview remove(TenantId t, UUID engagementId, UUID id) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ReportRules.editProblem((String) one(t, engagementId, id)[0]));
        jdbc.update("DELETE FROM ap_reports WHERE tenant_id = ? AND id = ? AND status = 'DRAFT'", t.getValue(), id);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview approve(TenantId t, UUID engagementId, UUID id, LocalDate reportDate, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Object[] r = one(t, engagementId, id);
        bad(ReportRules.approveProblem((String) r[0], r[1], by, teamRole(t, engagementId, by), reportDate));
        jdbc.update("UPDATE ap_reports SET status = 'APPROVED', report_date = ?, approved_by = ?, approved_at = now() WHERE tenant_id = ? AND id = ?", reportDate, by, t.getValue(), id);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview withdraw(TenantId t, UUID engagementId, UUID id, String reason) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ReportRules.withdrawProblem((String) one(t, engagementId, id)[0], reason));
        jdbc.update("UPDATE ap_reports SET status = 'DRAFT', report_date = NULL, approved_by = NULL, approved_at = NULL WHERE tenant_id = ? AND id = ?", t.getValue(), id);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview issue(TenantId t, UUID engagementId, UUID id, LocalDate on, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Object[] r = one(t, engagementId, id);
        bad(ReportRules.issueProblem((String) r[0], teamRole(t, engagementId, by), on, (LocalDate) r[2], LocalDate.now()));
        jdbc.update("UPDATE ap_reports SET status = 'SUPERSEDED', superseded_at = now() WHERE tenant_id = ? AND engagement_id = ? AND status = 'ISSUED'", t.getValue(), engagementId);
        jdbc.update("UPDATE ap_reports SET status = 'ISSUED', issued_by = ?, issued_on = ? WHERE tenant_id = ? AND id = ?", by, on, t.getValue(), id);
        return overview(t, engagementId);
    }

    /** status, created_by, report_date. */
    private Object[] one(TenantId t, UUID engagementId, UUID id) {
        List<Object[]> l = jdbc.query("SELECT status, created_by, report_date FROM ap_reports WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, LocalDate.class)}, t.getValue(), engagementId, id);
        if (l.isEmpty()) throw new ResourceNotFoundException("Report", id.toString());
        return l.get(0);
    }

    private String teamRole(TenantId t, UUID engagementId, UUID user) {
        List<String> r = jdbc.query("SELECT et.team_role FROM ap_engagement_team et JOIN ap_members m ON m.id = et.member_id AND m.tenant_id = et.tenant_id "
                + "WHERE et.tenant_id = ? AND et.engagement_id = ? AND m.user_id = ? AND et.active AND m.active LIMIT 1", (rs, i) -> rs.getString(1), t.getValue(), engagementId, user);
        return r.isEmpty() ? null : r.get(0);
    }

    private int n(String sql, Object... args) {
        Integer c = jdbc.queryForObject(sql, Integer.class, args);
        return c == null ? 0 : c;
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
