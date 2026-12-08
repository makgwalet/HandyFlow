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

import java.time.LocalDate;
import java.util.*;

/** Committee meetings, the pack of issued reports and the decisions taken (V1142). Committee members read; the head of audit prepares. */
@Service
@RequiredArgsConstructor
public class AuditCommitteeMeetingService {
    public record MeetingRow(UUID id, String title, LocalDate meetingDate, String status, int reports, int decisions, int openDecisions) {}
    public record PackReport(UUID reportId, String title, String engagementName, int version, String issuedAt, String status) {}
    public record DecisionRow(UUID id, String decision, String ownerName, LocalDate dueDate, String status, boolean overdue, String doneNote, String doneAt) {}
    public record MeetingView(UUID id, String title, LocalDate meetingDate, String agenda, String status, List<PackReport> pack, List<DecisionRow> decisions) {}
    public record SectionRow(int position, String title, String body) {}
    public record PackReportView(PackReport report, List<SectionRow> sections) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final AuditCommitteeNotifier notifier;

    private static void bad(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, CommitteeRules.INVALID_CODE); }
    private static void state(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, CommitteeRules.STATE_CODE); }
    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private String statusOf(UUID t, UUID id) {
        return jdbc.queryForList("SELECT status FROM audit_committee_meetings WHERE tenant_id = ? AND id = ?", String.class, t, id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditCommitteeMeeting", id.toString()));
    }

    @Transactional(readOnly = true)
    public List<MeetingRow> list(TenantId tenant, LocalDate today) {
        return jdbc.query("""
                SELECT m.id, m.title, m.meeting_date, m.status,
                       (SELECT count(*) FROM audit_committee_pack_items p WHERE p.meeting_id = m.id),
                       (SELECT count(*) FROM audit_committee_decisions d WHERE d.meeting_id = m.id),
                       (SELECT count(*) FROM audit_committee_decisions d WHERE d.meeting_id = m.id AND d.status = 'OPEN')
                  FROM audit_committee_meetings m WHERE m.tenant_id = ? ORDER BY m.meeting_date DESC, m.created_at DESC""",
                (rs, i) -> new MeetingRow((UUID) rs.getObject(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getInt(7)), tenant.getValue());
    }

    private List<PackReport> pack(UUID meetingId) {
        return jdbc.query("""
                SELECT r.id, r.title, e.name, r.version, r.issued_at::text, r.status FROM audit_committee_pack_items p JOIN audit_reports r ON r.id = p.report_id
                  JOIN audit_engagements e ON e.id = r.engagement_id WHERE p.meeting_id = ? ORDER BY e.name, r.version""",
                (rs, i) -> new PackReport((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getString(5), rs.getString(6)), meetingId);
    }

    @Transactional(readOnly = true)
    public MeetingView get(TenantId tenant, UUID id, LocalDate today) {
        UUID t = tenant.getValue();
        statusOf(t, id);
        List<DecisionRow> decisions = jdbc.query("SELECT id, decision, owner_name, due_date, status, done_note, done_at::text FROM audit_committee_decisions WHERE meeting_id = ? ORDER BY recorded_at",
                (rs, i) -> new DecisionRow((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5),
                        CommitteeRules.overdue(rs.getString(5), rs.getObject(4, LocalDate.class), today), rs.getString(6), rs.getString(7)), id);
        return jdbc.query("SELECT id, title, meeting_date, agenda, status FROM audit_committee_meetings WHERE tenant_id = ? AND id = ?",
                (rs, i) -> new MeetingView((UUID) rs.getObject(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4), rs.getString(5), pack((UUID) rs.getObject(1)), decisions), t, id).get(0);
    }

    @Transactional
    public MeetingView create(TenantId tenant, String title, LocalDate date, String agenda, UUID by, LocalDate today) {
        bad(CommitteeRules.meetingProblem(title, date, agenda));
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO audit_committee_meetings (id, tenant_id, title, meeting_date, agenda, created_by) VALUES (?, ?, ?, ?, ?, ?)", id, tenant.getValue(), title.trim(), date, clean(agenda), by);
        trail.record(tenant, "AUDIT_COMMITTEE_MEETING_CREATED", "AUDIT_COMMITTEE_MEETING", id, null, Map.of("title", title.trim(), "date", date.toString()));
        notifier.scheduled(tenant, id, by, title.trim(), date);
        return get(tenant, id, today);
    }

    @Transactional
    public MeetingView update(TenantId tenant, UUID id, String title, LocalDate date, String agenda, UUID by, LocalDate today) {
        state(CommitteeRules.plannedOnly(statusOf(tenant.getValue(), id)));
        bad(CommitteeRules.meetingProblem(title, date, agenda));
        jdbc.update("UPDATE audit_committee_meetings SET title = ?, meeting_date = ?, agenda = ? WHERE tenant_id = ? AND id = ?", title.trim(), date, clean(agenda), tenant.getValue(), id);
        trail.record(tenant, "AUDIT_COMMITTEE_MEETING_EDITED", "AUDIT_COMMITTEE_MEETING", id, null, Map.of("title", title.trim(), "date", date.toString()));
        return get(tenant, id, today);
    }

    @Transactional
    public MeetingView move(TenantId tenant, UUID id, String to, UUID by, LocalDate today) {
        String from = statusOf(tenant.getValue(), id);
        state(CommitteeRules.moveProblem(from, to));
        jdbc.update("UPDATE audit_committee_meetings SET status = ?, closed_at = now() WHERE tenant_id = ? AND id = ?", to, tenant.getValue(), id);
        trail.record(tenant, "AUDIT_COMMITTEE_MEETING_" + to, "AUDIT_COMMITTEE_MEETING", id, Map.of("status", from), Map.of("status", to));
        return get(tenant, id, today);
    }

    @Transactional
    public MeetingView addReport(TenantId tenant, UUID id, UUID reportId, UUID by, LocalDate today) {
        UUID t = tenant.getValue();
        String reportStatus = jdbc.queryForList("SELECT status FROM audit_reports WHERE tenant_id = ? AND id = ?", String.class, t, reportId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditReport", reportId.toString()));
        state(CommitteeRules.packProblem(statusOf(t, id), reportStatus));
        jdbc.update("INSERT INTO audit_committee_pack_items (meeting_id, report_id, tenant_id, added_by) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING", id, reportId, t, by);
        trail.record(tenant, "AUDIT_COMMITTEE_PACK_REPORT_ADDED", "AUDIT_COMMITTEE_MEETING", id, null, Map.of("reportId", reportId.toString()));
        jdbc.query("SELECT m.title, m.meeting_date, r.title FROM audit_committee_meetings m, audit_reports r WHERE m.tenant_id = ? AND m.id = ? AND r.id = ?",
                rs -> { notifier.packAdded(tenant, id, by, rs.getString(1), rs.getObject(2, LocalDate.class), rs.getString(3)); }, t, id, reportId);
        return get(tenant, id, today);
    }

    @Transactional
    public MeetingView removeReport(TenantId tenant, UUID id, UUID reportId, UUID by, LocalDate today) {
        state(CommitteeRules.plannedOnly(statusOf(tenant.getValue(), id)));
        jdbc.update("DELETE FROM audit_committee_pack_items WHERE meeting_id = ? AND report_id = ? AND tenant_id = ?", id, reportId, tenant.getValue());
        trail.record(tenant, "AUDIT_COMMITTEE_PACK_REPORT_REMOVED", "AUDIT_COMMITTEE_MEETING", id, Map.of("reportId", reportId.toString()), null);
        return get(tenant, id, today);
    }

    @Transactional
    public MeetingView addDecision(TenantId tenant, UUID id, String decision, String owner, LocalDate due, UUID by, LocalDate today) {
        String problem = CommitteeRules.decisionProblem(statusOf(tenant.getValue(), id), decision, owner);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, CommitteeRules.STATE_CODE);
        UUID did = UUID.randomUUID();
        jdbc.update("INSERT INTO audit_committee_decisions (id, tenant_id, meeting_id, decision, owner_name, due_date, recorded_by) VALUES (?, ?, ?, ?, ?, ?, ?)", did, tenant.getValue(), id, decision.trim(), clean(owner), due, by);
        trail.record(tenant, "AUDIT_COMMITTEE_DECISION_RECORDED", "AUDIT_COMMITTEE_MEETING", id, null, Map.of("decisionId", did.toString()));
        return get(tenant, id, today);
    }

    @Transactional
    public MeetingView markDone(TenantId tenant, UUID id, UUID decisionId, String note, UUID by, LocalDate today) {
        UUID t = tenant.getValue();
        String status = jdbc.queryForList("SELECT status FROM audit_committee_decisions WHERE tenant_id = ? AND meeting_id = ? AND id = ?", String.class, t, id, decisionId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditCommitteeDecision", decisionId.toString()));
        state(CommitteeRules.doneProblem(status, note));
        jdbc.update("UPDATE audit_committee_decisions SET status = 'DONE', done_note = ?, done_at = now() WHERE id = ?", note.trim(), decisionId);
        trail.record(tenant, "AUDIT_COMMITTEE_DECISION_DONE", "AUDIT_COMMITTEE_MEETING", id, Map.of("decisionId", decisionId.toString(), "status", "OPEN"), Map.of("status", "DONE"));
        return get(tenant, id, today);
    }

    /** A report in this meeting's pack, for committee members. Only reports in the pack of a meeting that has not been cancelled can be read this way; each read is put on the audit trail. */
    @Transactional
    public PackReportView readReport(TenantId tenant, UUID meetingId, UUID reportId, UUID reader) {
        UUID t = tenant.getValue();
        statusOf(t, meetingId);
        if (jdbc.queryForObject("SELECT count(*) FROM audit_committee_pack_items p JOIN audit_committee_meetings m ON m.id = p.meeting_id WHERE p.meeting_id = ? AND p.report_id = ? AND m.tenant_id = ? AND m.status <> 'CANCELLED'", Integer.class, meetingId, reportId, t) == 0)
            throw new ResourceNotFoundException("AuditReport", reportId.toString());
        PackReport head = pack(meetingId).stream().filter(r -> r.reportId().equals(reportId)).findFirst().orElseThrow(() -> new ResourceNotFoundException("AuditReport", reportId.toString()));
        List<SectionRow> sections = jdbc.query("SELECT position, title, body FROM audit_report_sections WHERE tenant_id = ? AND report_id = ? ORDER BY position",
                (rs, i) -> new SectionRow(rs.getInt(1), rs.getString(2), rs.getString(3)), t, reportId);
        trail.record(tenant, "AUDIT_COMMITTEE_REPORT_READ", "AUDIT_REPORT", reportId, null, Map.of("meetingId", meetingId.toString(), "reader", String.valueOf(reader)));
        return new PackReportView(head, sections);
    }
}
