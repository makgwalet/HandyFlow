package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/** Committee members acknowledge or question the reports in a meeting pack; the head of audit answers (V1145). */
@Service
@RequiredArgsConstructor
public class AuditCommitteeResponseService {
    public record ResponseRow(UUID id, UUID reportId, UUID userId, String name, String kind, String body, String answer, String answeredAt, String createdAt) {}
    public record Overview(UUID meetingId, int reportsInPack, int acknowledgedByMe, int unacknowledgedByMe, int openQuestions, List<UUID> myAcknowledged, List<ResponseRow> responses) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final AuditCommitteeNotifier notifier;

    private static void bad(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, CommitteeResponseRules.INVALID_CODE); }
    private static void state(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, CommitteeResponseRules.STATE_CODE); }
    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private String reportTitle(UUID t, UUID reportId) {
        return jdbc.queryForList("SELECT title FROM audit_reports WHERE tenant_id = ? AND id = ?", String.class, t, reportId).stream().findFirst().orElse("a report");
    }

    private String personName(UUID t, UUID userId) {
        return jdbc.queryForList("SELECT COALESCE(NULLIF(trim(coalesce(first_name,'') || ' ' || coalesce(last_name,'')), ''), 'A committee member') FROM users WHERE id = ?", String.class, userId).stream().findFirst().orElse("A committee member");
    }

    private void requireOpen(UUID t, UUID meetingId, UUID reportId) {
        String status = jdbc.queryForList("SELECT status FROM audit_committee_meetings WHERE tenant_id = ? AND id = ?", String.class, t, meetingId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditCommitteeMeeting", meetingId.toString()));
        boolean inPack = Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM audit_committee_pack_items WHERE tenant_id = ? AND meeting_id = ? AND report_id = ?)", Boolean.class, t, meetingId, reportId));
        state(CommitteeResponseRules.openProblem(status, inPack));
    }

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenant, UUID meetingId, UUID me) {
        UUID t = tenant.getValue();
        jdbc.queryForList("SELECT 1 FROM audit_committee_meetings WHERE tenant_id = ? AND id = ?", Integer.class, t, meetingId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditCommitteeMeeting", meetingId.toString()));
        List<ResponseRow> rows = jdbc.query("""
                SELECT r.id, r.report_id, r.user_id, COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown'), r.kind, r.body, r.answer, r.answered_at::text, r.created_at::text
                  FROM audit_committee_responses r LEFT JOIN users u ON u.id = r.user_id WHERE r.tenant_id = ? AND r.meeting_id = ? ORDER BY r.created_at""",
                (rs, i) -> new ResponseRow((UUID) rs.getObject(1), (UUID) rs.getObject(2), (UUID) rs.getObject(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9)), t, meetingId);
        int inPack = jdbc.queryForObject("SELECT count(*) FROM audit_committee_pack_items WHERE tenant_id = ? AND meeting_id = ?", Integer.class, t, meetingId);
        List<UUID> myAck = rows.stream().filter(r -> "ACKNOWLEDGED".equals(r.kind()) && r.userId().equals(me)).map(ResponseRow::reportId).toList();
        int mine = myAck.size();
        int open = (int) rows.stream().filter(r -> "QUESTION".equals(r.kind()) && r.answer() == null).count();
        return new Overview(meetingId, inPack, mine, CommitteeResponseRules.unacknowledged(inPack, mine), open, myAck, rows);
    }

    @Transactional
    public Overview acknowledge(TenantId tenant, UUID meetingId, UUID reportId, String note, UUID me) {
        UUID t = tenant.getValue();
        requireOpen(t, meetingId, reportId);
        boolean already = Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM audit_committee_responses WHERE meeting_id = ? AND report_id = ? AND user_id = ? AND kind = 'ACKNOWLEDGED')", Boolean.class, meetingId, reportId, me));
        state(CommitteeResponseRules.acknowledgeProblem(already, note));
        jdbc.update("INSERT INTO audit_committee_responses (tenant_id, meeting_id, report_id, user_id, kind, body) VALUES (?, ?, ?, ?, 'ACKNOWLEDGED', ?)", t, meetingId, reportId, me, clean(note));
        trail.record(tenant, "AUDIT_COMMITTEE_REPORT_ACKNOWLEDGED", "AUDIT_COMMITTEE_MEETING", meetingId, null, Map.of("reportId", reportId.toString()));
        return overview(tenant, meetingId, me);
    }

    @Transactional
    public Overview ask(TenantId tenant, UUID meetingId, UUID reportId, String question, UUID me) {
        UUID t = tenant.getValue();
        requireOpen(t, meetingId, reportId);
        bad(CommitteeResponseRules.questionProblem(question));
        jdbc.update("INSERT INTO audit_committee_responses (tenant_id, meeting_id, report_id, user_id, kind, body) VALUES (?, ?, ?, ?, 'QUESTION', ?)", t, meetingId, reportId, me, question.trim());
        trail.record(tenant, "AUDIT_COMMITTEE_QUESTION_RAISED", "AUDIT_COMMITTEE_MEETING", meetingId, null, Map.of("reportId", reportId.toString()));
        notifier.questionRaised(tenant, meetingId, me, personName(t, me), reportTitle(t, reportId), question.trim());
        return overview(tenant, meetingId, me);
    }

    @Transactional
    public Overview answer(TenantId tenant, UUID meetingId, UUID responseId, String answer, UUID by) {
        UUID t = tenant.getValue();
        Map<String, Object> r = jdbc.queryForList("SELECT kind, answer FROM audit_committee_responses WHERE tenant_id = ? AND meeting_id = ? AND id = ?", t, meetingId, responseId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditCommitteeResponse", responseId.toString()));
        String problem = CommitteeResponseRules.answerProblem((String) r.get("kind"), r.get("answer") != null, answer);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, CommitteeResponseRules.INVALID_CODE);
        jdbc.update("UPDATE audit_committee_responses SET answer = ?, answered_by = ?, answered_at = now() WHERE id = ?", answer.trim(), by, responseId);
        trail.record(tenant, "AUDIT_COMMITTEE_QUESTION_ANSWERED", "AUDIT_COMMITTEE_MEETING", meetingId, null, Map.of("responseId", responseId.toString()));
        jdbc.query("SELECT user_id, report_id FROM audit_committee_responses WHERE id = ?",
                rs -> { notifier.answered(tenant, meetingId, (UUID) rs.getObject(1), by, reportTitle(t, (UUID) rs.getObject(2)), answer.trim()); }, responseId);
        return overview(tenant, meetingId, by);
    }
}
