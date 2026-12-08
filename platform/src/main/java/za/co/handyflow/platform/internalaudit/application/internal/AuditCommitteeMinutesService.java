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

import java.util.Map;
import java.util.UUID;

/** Minutes of a held committee meeting: drafted by the head of audit, approved once, then frozen (V1148). */
@Service
@RequiredArgsConstructor
public class AuditCommitteeMinutesService {
    public record Minutes(UUID meetingId, String meetingStatus, boolean exists, String body, String status, String updatedBy, String updatedAt, String approvedBy, String approvedAt) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    private String meetingStatus(UUID t, UUID meetingId) {
        return jdbc.queryForList("SELECT status FROM audit_committee_meetings WHERE tenant_id = ? AND id = ?", String.class, t, meetingId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditCommitteeMeeting", meetingId.toString()));
    }

    private String minutesStatus(UUID t, UUID meetingId) {
        return jdbc.queryForList("SELECT status FROM audit_committee_minutes WHERE tenant_id = ? AND meeting_id = ?", String.class, t, meetingId).stream().findFirst().orElse(null);
    }

    @Transactional(readOnly = true)
    public Minutes get(TenantId tenant, UUID meetingId) {
        UUID t = tenant.getValue();
        String ms = meetingStatus(t, meetingId);
        return jdbc.query("""
                SELECT m.body, m.status, COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown'), m.updated_at::text,
                       COALESCE(NULLIF(trim(coalesce(a.first_name,'') || ' ' || coalesce(a.last_name,'')), ''), CASE WHEN m.approved_by IS NULL THEN NULL ELSE 'Unknown' END), m.approved_at::text
                  FROM audit_committee_minutes m LEFT JOIN users u ON u.id = m.updated_by LEFT JOIN users a ON a.id = m.approved_by WHERE m.tenant_id = ? AND m.meeting_id = ?""",
                (rs, i) -> new Minutes(meetingId, ms, true, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)), t, meetingId)
                .stream().findFirst().orElse(new Minutes(meetingId, ms, false, null, null, null, null, null, null));
    }

    @Transactional
    public Minutes save(TenantId tenant, UUID meetingId, String body, UUID by) {
        UUID t = tenant.getValue();
        String problem = CommitteeMinutesRules.saveProblem(meetingStatus(t, meetingId), minutesStatus(t, meetingId), body);
        if (problem != null) throw new HandyFlowException(problem, "APPROVED".equals(minutesStatus(t, meetingId)) || problem.startsWith("Minutes can be") ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST,
                problem.startsWith("Write") ? CommitteeMinutesRules.INVALID_CODE : CommitteeMinutesRules.STATE_CODE);
        jdbc.update("INSERT INTO audit_committee_minutes (meeting_id, tenant_id, body, updated_by, updated_at) VALUES (?, ?, ?, ?, now()) "
                + "ON CONFLICT (meeting_id) DO UPDATE SET body = EXCLUDED.body, updated_by = EXCLUDED.updated_by, updated_at = now()", meetingId, t, body.trim(), by);
        trail.record(tenant, "AUDIT_COMMITTEE_MINUTES_SAVED", "AUDIT_COMMITTEE_MEETING", meetingId, null, Map.of("length", body.trim().length()));
        return get(tenant, meetingId);
    }

    @Transactional
    public Minutes approve(TenantId tenant, UUID meetingId, UUID by) {
        UUID t = tenant.getValue();
        meetingStatus(t, meetingId);
        String problem = CommitteeMinutesRules.approveProblem(minutesStatus(t, meetingId));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, CommitteeMinutesRules.STATE_CODE);
        jdbc.update("UPDATE audit_committee_minutes SET status = 'APPROVED', approved_by = ?, approved_at = now() WHERE tenant_id = ? AND meeting_id = ? AND status = 'DRAFT'", by, t, meetingId);
        trail.record(tenant, "AUDIT_COMMITTEE_MINUTES_APPROVED", "AUDIT_COMMITTEE_MEETING", meetingId, Map.of("status", "DRAFT"), Map.of("status", "APPROVED"));
        return get(tenant, meetingId);
    }
}
