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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The audit programme of an engagement: a published template copied in as a snapshot, with a status and conclusion per step. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class ProgrammeService {

    public record Step(UUID id, int seq, String title, String objective, String assertion, String testType, UUID riskId, String riskArea, String status,
                       UUID assignee, String conclusion, String naReason, UUID doneBy, OffsetDateTime doneAt) {}
    public record Programme(UUID id, String name, int version, List<Step> steps) {}
    public record Uncovered(UUID riskId, String area, String finalLevel, boolean significant) {}
    public record Overview(List<Programme> programmes, List<Uncovered> uncoveredRisks) {}
    public record StepBody(String status, String conclusion, String naReason, UUID assignee, UUID riskId) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        status(t, engagementId);
        List<Programme> out = new ArrayList<>();
        for (Object[] p : jdbc.query("SELECT id, name, version FROM ap_engagement_programmes WHERE tenant_id = ? AND engagement_id = ? ORDER BY created_at, name",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3)}, t.getValue(), engagementId)) {
            List<Step> steps = jdbc.query("SELECT s.id, s.seq, s.title, s.objective, s.assertion, s.test_type, s.risk_id, r.area, s.status, s.assignee, s.conclusion, s.na_reason, s.done_by, s.done_at "
                            + "FROM ap_programme_steps s LEFT JOIN ap_risks r ON r.id = s.risk_id AND r.tenant_id = s.tenant_id "
                            + "WHERE s.tenant_id = ? AND s.engagement_id = ? AND s.programme_id = ? ORDER BY s.seq",
                    (rs, i) -> new Step(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8),
                            rs.getString(9), rs.getObject(10, UUID.class), rs.getString(11), rs.getString(12), rs.getObject(13, UUID.class), rs.getObject(14, OffsetDateTime.class)),
                    t.getValue(), engagementId, p[0]);
            out.add(new Programme((UUID) p[0], (String) p[1], (Integer) p[2], steps));
        }
        List<Uncovered> uncovered = jdbc.query("SELECT r.id, r.area, r.final_level, r.significant FROM ap_risks r WHERE r.tenant_id = ? AND r.engagement_id = ? "
                        + "AND (r.final_level = 'HIGH' OR r.significant) AND NOT EXISTS (SELECT 1 FROM ap_programme_steps s WHERE s.tenant_id = r.tenant_id AND s.risk_id = r.id) ORDER BY r.area",
                (rs, i) -> new Uncovered(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4)), t.getValue(), engagementId);
        return new Overview(out, uncovered);
    }

    /** Copies the published version of a programme template into the engagement. */
    @Transactional
    public Overview add(TenantId t, UUID engagementId, UUID templateId, UUID by) {
        String engStatus = status(t, engagementId);
        List<Object[]> tpl = jdbc.query("SELECT kind, name FROM ap_method_templates WHERE tenant_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getString(1), rs.getString(2)}, t.getValue(), templateId);
        if (tpl.isEmpty()) throw new ResourceNotFoundException("Methodology template", templateId.toString());
        List<Object[]> pub = jdbc.query("SELECT id, version FROM ap_method_versions WHERE tenant_id = ? AND template_id = ? AND status = 'PUBLISHED'",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getInt(2)}, t.getValue(), templateId);
        boolean added = !pub.isEmpty() && count("SELECT count(*) FROM ap_engagement_programmes WHERE tenant_id = ? AND engagement_id = ? AND version_id = ?", t.getValue(), engagementId, pub.get(0)[0]) > 0;
        bad(ProgrammeRules.instantiateProblem(engStatus, "PROGRAMME".equals(tpl.get(0)[0]), !pub.isEmpty(), added));
        UUID versionId = (UUID) pub.get(0)[0];
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_engagement_programmes (id, tenant_id, engagement_id, template_id, version_id, name, version, created_by) VALUES (?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, templateId, versionId, tpl.get(0)[1], pub.get(0)[1], by);
        jdbc.update("INSERT INTO ap_programme_steps (tenant_id, engagement_id, programme_id, seq, title, objective, assertion, test_type) "
                        + "SELECT ?, ?, ?, seq, title, objective, assertion, test_type FROM ap_method_procedures WHERE tenant_id = ? AND version_id = ? ORDER BY seq",
                t.getValue(), engagementId, id, t.getValue(), versionId);
        return overview(t, engagementId);
    }

    /** Removing a programme is allowed only while none of its steps has been worked on. */
    @Transactional
    public Overview remove(TenantId t, UUID engagementId, UUID programmeId) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        if (count("SELECT count(*) FROM ap_engagement_programmes WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, programmeId) == 0)
            throw new ResourceNotFoundException("Programme", programmeId.toString());
        if (count("SELECT count(*) FROM ap_programme_steps WHERE tenant_id = ? AND programme_id = ? AND (status <> 'NOT_STARTED' OR conclusion IS NOT NULL)", t.getValue(), programmeId) > 0)
            throw new HandyFlowException("Work has started on this programme; mark steps not applicable instead of removing it", HttpStatus.CONFLICT, "STATE");
        jdbc.update("DELETE FROM ap_programme_steps WHERE tenant_id = ? AND programme_id = ?", t.getValue(), programmeId);
        jdbc.update("DELETE FROM ap_engagement_programmes WHERE tenant_id = ? AND id = ?", t.getValue(), programmeId);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview updateStep(TenantId t, UUID engagementId, UUID stepId, StepBody b, UUID by) {
        String engStatus = status(t, engagementId);
        if (count("SELECT count(*) FROM ap_programme_steps WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, stepId) == 0)
            throw new ResourceNotFoundException("Step", stepId.toString());
        bad(ProgrammeRules.stepProblem(engStatus, b.status(), b.conclusion(), b.naReason()));
        if (b.riskId() != null && count("SELECT count(*) FROM ap_risks WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, b.riskId()) == 0)
            throw new HandyFlowException("That risk is not on this engagement", HttpStatus.BAD_REQUEST, "INVALID");
        if (b.assignee() != null && count("SELECT count(*) FROM ap_engagement_team et JOIN ap_members m ON m.id = et.member_id AND m.tenant_id = et.tenant_id WHERE et.tenant_id = ? AND et.engagement_id = ? AND et.active AND m.user_id = ?", t.getValue(), engagementId, b.assignee()) == 0)
            throw new HandyFlowException("The assignee is not on the engagement team", HttpStatus.BAD_REQUEST, "INVALID");
        boolean done = "DONE".equals(b.status());
        jdbc.update("UPDATE ap_programme_steps SET status = ?, conclusion = ?, na_reason = ?, assignee = ?, risk_id = ?, "
                        + "done_by = CASE WHEN ? THEN COALESCE(done_by, ?) ELSE NULL END, done_at = CASE WHEN ? THEN COALESCE(done_at, now()) ELSE NULL END, updated_at = now() "
                        + "WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.status(), blank(b.conclusion()), "NOT_APPLICABLE".equals(b.status()) ? blank(b.naReason()) : null, b.assignee(), b.riskId(), done, by, done, t.getValue(), engagementId, stepId);
        return overview(t, engagementId);
    }

    // ---- helpers ----

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
