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

/** The register of suspected reportable irregularities and non-compliance, with the dates the firm sends its reports. Every query is limited to the firm. */
@Service("auditPracticeIrregularityService")
@RequiredArgsConstructor
public class IrregularityService {

    public record Event(String action, LocalDate onDate, String note, UUID by, OffsetDateTime at) {}
    public record Matter(UUID id, String reference, UUID engagementId, String engagementReference, String category, String description, LocalDate identifiedOn,
                         String status, LocalDate firstReportSentOn, LocalDate boardNotifiedOn, LocalDate secondReportSentOn, String secondReportOutcome,
                         String conclusionNote, IrregularityRules.Tracker tracker, boolean needsAttention, List<Event> history) {}
    public record CreateBody(String category, String description, LocalDate identifiedOn) {}
    public record NoteBody(String note) {}
    public record DateBody(LocalDate sentOn, String note) {}
    public record SecondBody(LocalDate sentOn, String outcome, String note) {}

    private static final String SELECT = "SELECT i.id, i.reference, i.engagement_id, e.reference, i.category, i.description, i.identified_on, i.status, i.first_report_sent_on, "
            + "i.board_notified_on, i.second_report_sent_on, i.second_report_outcome, i.conclusion_note FROM ap_irregularities i JOIN ap_engagements e ON e.id = i.engagement_id AND e.tenant_id = i.tenant_id ";

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Matter> forEngagement(TenantId t, UUID engagementId) {
        requireEngagement(t, engagementId);
        return jdbc.query(SELECT + "WHERE i.tenant_id = ? AND i.engagement_id = ? ORDER BY i.identified_on DESC, i.reference DESC",
                (rs, n) -> matter(rs, true, t), t.getValue(), engagementId);
    }

    /** Every matter of the firm that is not concluded, overdue ones first. */
    @Transactional(readOnly = true)
    public List<Matter> open(TenantId t) {
        List<Matter> all = jdbc.query(SELECT + "WHERE i.tenant_id = ? AND i.status IN ('ASSESSING', 'REPORTED') ORDER BY i.identified_on, i.reference",
                (rs, n) -> matter(rs, false, t), t.getValue());
        return all.stream().sorted((a, b) -> Boolean.compare(b.needsAttention(), a.needsAttention())).toList();
    }

    @Transactional
    public Matter create(TenantId t, UUID engagementId, CreateBody b, UUID by) {
        requireEngagement(t, engagementId);
        bad(IrregularityRules.createProblem(b.category(), b.description(), b.identifiedOn(), LocalDate.now()));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-irregularity");
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(CAST(substring(reference from 4) AS int)), 0) + 1 FROM ap_irregularities WHERE tenant_id = ?", Integer.class, t.getValue());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_irregularities (id, tenant_id, engagement_id, reference, category, description, identified_on, created_by) VALUES (?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, String.format("RI-%04d", next == null ? 1 : next), b.category(), b.description().trim(), b.identifiedOn(), by);
        log(t, id, "IDENTIFIED", b.identifiedOn(), null, by);
        return one(t, id);
    }

    @Transactional
    public Matter conclude(TenantId t, UUID id, NoteBody b, UUID by) {
        Matter m = one(t, id);
        bad(IrregularityRules.concludeProblem(m.category(), m.status(), teamRole(t, m.engagementId(), by), b.note()));
        String to = IrregularityRules.RI.equals(m.category()) ? "NOT_REPORTABLE" : "CLOSED";
        jdbc.update("UPDATE ap_irregularities SET status = ?, conclusion_note = ? WHERE tenant_id = ? AND id = ?", to, b.note().trim(), t.getValue(), id);
        log(t, id, "NOT_REPORTABLE".equals(to) ? "CONCLUDED_NOT_REPORTABLE" : "CLOSED", null, b.note().trim(), by);
        return one(t, id);
    }

    @Transactional
    public Matter firstReport(TenantId t, UUID id, DateBody b, UUID by) {
        Matter m = one(t, id);
        bad(IrregularityRules.firstReportProblem(m.category(), m.status(), teamRole(t, m.engagementId(), by), b.sentOn(), m.identifiedOn(), LocalDate.now()));
        jdbc.update("UPDATE ap_irregularities SET status = 'REPORTED', first_report_sent_on = ? WHERE tenant_id = ? AND id = ?", b.sentOn(), t.getValue(), id);
        log(t, id, "FIRST_REPORT_SENT", b.sentOn(), blank(b.note()), by);
        return one(t, id);
    }

    @Transactional
    public Matter boardNotice(TenantId t, UUID id, DateBody b, UUID by) {
        Matter m = one(t, id);
        bad(IrregularityRules.boardNoticeProblem(m.status(), m.firstReportSentOn(), m.boardNotifiedOn(), teamRole(t, m.engagementId(), by), b.sentOn(), LocalDate.now()));
        jdbc.update("UPDATE ap_irregularities SET board_notified_on = ? WHERE tenant_id = ? AND id = ?", b.sentOn(), t.getValue(), id);
        log(t, id, "BOARD_NOTIFIED", b.sentOn(), blank(b.note()), by);
        return one(t, id);
    }

    @Transactional
    public Matter secondReport(TenantId t, UUID id, SecondBody b, UUID by) {
        Matter m = one(t, id);
        bad(IrregularityRules.secondReportProblem(m.status(), m.firstReportSentOn(), teamRole(t, m.engagementId(), by), b.sentOn(), b.outcome(), b.note(), LocalDate.now()));
        jdbc.update("UPDATE ap_irregularities SET status = 'CLOSED', second_report_sent_on = ?, second_report_outcome = ? WHERE tenant_id = ? AND id = ?", b.sentOn(), b.outcome(), t.getValue(), id);
        log(t, id, "SECOND_REPORT_SENT", b.sentOn(), blank(b.note()), by);
        return one(t, id);
    }

    private Matter one(TenantId t, UUID id) {
        List<Matter> r = jdbc.query(SELECT + "WHERE i.tenant_id = ? AND i.id = ?", (rs, n) -> matter(rs, true, t), t.getValue(), id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Irregularity", id.toString());
        return r.get(0);
    }

    private Matter matter(java.sql.ResultSet rs, boolean withHistory, TenantId t) throws java.sql.SQLException {
        UUID id = rs.getObject(1, UUID.class);
        LocalDate first = rs.getObject(9, LocalDate.class), board = rs.getObject(10, LocalDate.class), second = rs.getObject(11, LocalDate.class);
        IrregularityRules.Tracker tr = IrregularityRules.tracker(first, board, second, LocalDate.now());
        String status = rs.getString(8);
        boolean attention = "REPORTED".equals(status) && IrregularityRules.needsAttention(tr);
        return new Matter(id, rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class), status,
                first, board, second, rs.getString(12), rs.getString(13), tr, attention, withHistory ? history(t, id) : List.of());
    }

    private List<Event> history(TenantId t, UUID id) {
        return jdbc.query("SELECT action, on_date, note, by_user, at FROM ap_irregularity_history WHERE tenant_id = ? AND irregularity_id = ? ORDER BY at, id",
                (rs, i) -> new Event(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getObject(5, OffsetDateTime.class)), t.getValue(), id);
    }

    private void log(TenantId t, UUID id, String action, LocalDate on, String note, UUID by) {
        jdbc.update("INSERT INTO ap_irregularity_history (tenant_id, irregularity_id, action, on_date, note, by_user) VALUES (?,?,?,?,?,?)", t.getValue(), id, action, on, note, by);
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
