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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The firm's quality management register: risks, responses, monitoring checks and deficiencies. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class QualityManagementService {

    public record Check(LocalDate checkedOn, String result, String note) {}
    public record Response(UUID id, String ref, String description, String ownerName, String status, Check lastCheck) {}
    public record Risk(UUID id, String ref, String area, String description, String status, List<Response> responses) {}
    public record Deficiency(UUID id, String ref, String riskRef, String responseRef, String description, String status, String plan, String closingNote, LocalDate closedOn) {}
    public record Event(String entity, String action, String note, OffsetDateTime at) {}
    public record Overview(List<Risk> risks, List<Deficiency> deficiencies, List<Event> recent) {}
    public record RiskBody(String area, String description) {}
    public record ResponseBody(String description, String ownerName) {}
    public record ReasonBody(String reason) {}
    public record CheckBody(LocalDate checkedOn, String result, String note) {}
    public record DeficiencyBody(UUID riskId, UUID responseId, String description) {}
    public record TextBody(String text) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId t) {
        List<Object[]> rr = jdbc.query("SELECT id, seq, area, description, status FROM ap_qm_risks WHERE tenant_id = ? ORDER BY seq",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5)}, t.getValue());
        List<Object[]> sp = jdbc.query("SELECT s.id, s.risk_id, s.seq, s.description, s.owner_name, s.status FROM ap_qm_responses s WHERE s.tenant_id = ? ORDER BY s.risk_id, s.seq",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6)}, t.getValue());
        List<Risk> risks = new ArrayList<>();
        for (Object[] r : rr) {
            int rseq = (Integer) r[1];
            List<Response> resp = new ArrayList<>();
            for (Object[] s : sp) {
                if (!s[1].equals(r[0])) continue;
                List<Check> c = jdbc.query("SELECT checked_on, result, note FROM ap_qm_checks WHERE tenant_id = ? AND response_id = ? ORDER BY checked_on DESC, created_at DESC LIMIT 1",
                        (rs, i) -> new Check(rs.getObject(1, LocalDate.class), rs.getString(2), rs.getString(3)), t.getValue(), s[0]);
                resp.add(new Response((UUID) s[0], String.format("QR-%02d.%d", rseq, (Integer) s[2]), (String) s[3], (String) s[4], (String) s[5], c.isEmpty() ? null : c.get(0)));
            }
            risks.add(new Risk((UUID) r[0], String.format("QR-%02d", rseq), (String) r[2], (String) r[3], (String) r[4], resp));
        }
        List<Deficiency> defs = jdbc.query("SELECT d.id, d.seq, r.seq, s.seq, d.description, d.status, d.plan, d.closing_note, d.closed_on FROM ap_qm_deficiencies d "
                        + "LEFT JOIN ap_qm_risks r ON r.id = d.risk_id AND r.tenant_id = d.tenant_id LEFT JOIN ap_qm_responses s ON s.id = d.response_id AND s.tenant_id = d.tenant_id "
                        + "WHERE d.tenant_id = ? ORDER BY d.seq",
                (rs, i) -> new Deficiency(rs.getObject(1, UUID.class), String.format("QD-%02d", rs.getInt(2)), rs.getObject(3) == null ? null : String.format("QR-%02d", rs.getInt(3)),
                        rs.getObject(4) == null || rs.getObject(3) == null ? null : String.format("QR-%02d.%d", rs.getInt(3), rs.getInt(4)), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getObject(9, LocalDate.class)), t.getValue());
        List<Event> ev = jdbc.query("SELECT entity, action, note, at FROM ap_qm_history WHERE tenant_id = ? ORDER BY at DESC, id DESC LIMIT 50",
                (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, OffsetDateTime.class)), t.getValue());
        return new Overview(risks, defs, ev);
    }

    @Transactional
    public Overview addRisk(TenantId t, RiskBody b, UUID by) {
        bad(QualityManagementRules.riskProblem(b.area(), b.description()));
        lock(t);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_qm_risks WHERE tenant_id = ?", Integer.class, t.getValue());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_qm_risks (id, tenant_id, seq, area, description, created_by) VALUES (?,?,?,?,?,?)", id, t.getValue(), next, b.area(), b.description().trim(), by);
        log(t, "RISK", id, "RAISED", null, by);
        return overview(t);
    }

    @Transactional
    public Overview editRisk(TenantId t, UUID id, RiskBody b, UUID by) {
        Object[] r = risk(t, id);
        bad(QualityManagementRules.activeProblem((String) r[1]));
        bad(QualityManagementRules.riskProblem(b.area(), b.description()));
        jdbc.update("UPDATE ap_qm_risks SET area = ?, description = ? WHERE tenant_id = ? AND id = ?", b.area(), b.description().trim(), t.getValue(), id);
        log(t, "RISK", id, "EDITED", "was: " + r[0], by);
        return overview(t);
    }

    @Transactional
    public Overview retireRisk(TenantId t, UUID id, String reason, UUID by) {
        Object[] r = risk(t, id);
        bad(QualityManagementRules.retireProblem((String) r[1], reason));
        jdbc.update("UPDATE ap_qm_risks SET status = 'RETIRED' WHERE tenant_id = ? AND id = ?", t.getValue(), id);
        jdbc.update("UPDATE ap_qm_responses SET status = 'RETIRED' WHERE tenant_id = ? AND risk_id = ?", t.getValue(), id);
        log(t, "RISK", id, "RETIRED", reason.trim(), by);
        return overview(t);
    }

    @Transactional
    public Overview addResponse(TenantId t, UUID riskId, ResponseBody b, UUID by) {
        bad(QualityManagementRules.activeProblem((String) risk(t, riskId)[1]));
        bad(QualityManagementRules.textProblem(b.description(), "Describe the response"));
        lock(t);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_qm_responses WHERE tenant_id = ? AND risk_id = ?", Integer.class, t.getValue(), riskId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_qm_responses (id, tenant_id, risk_id, seq, description, owner_name, created_by) VALUES (?,?,?,?,?,?,?)",
                id, t.getValue(), riskId, next, b.description().trim(), blank(b.ownerName()), by);
        log(t, "RESPONSE", id, "RAISED", null, by);
        return overview(t);
    }

    @Transactional
    public Overview editResponse(TenantId t, UUID id, ResponseBody b, UUID by) {
        Object[] r = response(t, id);
        bad(QualityManagementRules.activeProblem((String) r[1]));
        bad(QualityManagementRules.textProblem(b.description(), "Describe the response"));
        jdbc.update("UPDATE ap_qm_responses SET description = ?, owner_name = ? WHERE tenant_id = ? AND id = ?", b.description().trim(), blank(b.ownerName()), t.getValue(), id);
        log(t, "RESPONSE", id, "EDITED", "was: " + r[0], by);
        return overview(t);
    }

    @Transactional
    public Overview retireResponse(TenantId t, UUID id, String reason, UUID by) {
        Object[] r = response(t, id);
        bad(QualityManagementRules.retireProblem((String) r[1], reason));
        jdbc.update("UPDATE ap_qm_responses SET status = 'RETIRED' WHERE tenant_id = ? AND id = ?", t.getValue(), id);
        log(t, "RESPONSE", id, "RETIRED", reason.trim(), by);
        return overview(t);
    }

    @Transactional
    public Overview addCheck(TenantId t, UUID responseId, CheckBody b, UUID by) {
        Object[] r = response(t, responseId);
        bad(QualityManagementRules.checkProblem((String) r[1], b.result(), b.note(), b.checkedOn(), LocalDate.now()));
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_qm_checks (id, tenant_id, response_id, checked_on, result, note, checked_by) VALUES (?,?,?,?,?,?,?)",
                id, t.getValue(), responseId, b.checkedOn(), b.result(), blank(b.note()), by);
        log(t, "CHECK", id, b.result(), blank(b.note()), by);
        return overview(t);
    }

    @Transactional
    public Overview addDeficiency(TenantId t, DeficiencyBody b, UUID by) {
        bad(QualityManagementRules.textProblem(b.description(), "Describe the deficiency"));
        if (b.riskId() != null) risk(t, b.riskId());
        if (b.responseId() != null) response(t, b.responseId());
        lock(t);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_qm_deficiencies WHERE tenant_id = ?", Integer.class, t.getValue());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_qm_deficiencies (id, tenant_id, seq, risk_id, response_id, description, raised_by) VALUES (?,?,?,?,?,?,?)",
                id, t.getValue(), next, b.riskId(), b.responseId(), b.description().trim(), by);
        log(t, "DEFICIENCY", id, "RAISED", null, by);
        return overview(t);
    }

    @Transactional
    public Overview startRemediation(TenantId t, UUID id, String plan, UUID by) {
        Object[] d = deficiency(t, id);
        bad(QualityManagementRules.startProblem((String) d[0], plan));
        jdbc.update("UPDATE ap_qm_deficiencies SET status = 'REMEDIATING', plan = ? WHERE tenant_id = ? AND id = ?", plan.trim(), t.getValue(), id);
        log(t, "DEFICIENCY", id, "REMEDIATING", plan.trim(), by);
        return overview(t);
    }

    @Transactional
    public Overview close(TenantId t, UUID id, String note, UUID by) {
        Object[] d = deficiency(t, id);
        bad(QualityManagementRules.closeProblem((String) d[0], d[1], by, note));
        jdbc.update("UPDATE ap_qm_deficiencies SET status = 'CLOSED', closing_note = ?, closed_by = ?, closed_on = ? WHERE tenant_id = ? AND id = ?", note.trim(), by, LocalDate.now(), t.getValue(), id);
        log(t, "DEFICIENCY", id, "CLOSED", note.trim(), by);
        return overview(t);
    }

    /** description, status. */
    private Object[] risk(TenantId t, UUID id) {
        List<Object[]> l = jdbc.query("SELECT description, status FROM ap_qm_risks WHERE tenant_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getString(1), rs.getString(2)}, t.getValue(), id);
        if (l.isEmpty()) throw new ResourceNotFoundException("Quality risk", id.toString());
        return l.get(0);
    }

    /** description, status; a response of a retired risk is retired too. */
    private Object[] response(TenantId t, UUID id) {
        List<Object[]> l = jdbc.query("SELECT description, status FROM ap_qm_responses WHERE tenant_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getString(1), rs.getString(2)}, t.getValue(), id);
        if (l.isEmpty()) throw new ResourceNotFoundException("Quality response", id.toString());
        return l.get(0);
    }

    /** status, raised_by. */
    private Object[] deficiency(TenantId t, UUID id) {
        List<Object[]> l = jdbc.query("SELECT status, raised_by FROM ap_qm_deficiencies WHERE tenant_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class)}, t.getValue(), id);
        if (l.isEmpty()) throw new ResourceNotFoundException("Deficiency", id.toString());
        return l.get(0);
    }

    private void lock(TenantId t) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-qm");
    }

    private void log(TenantId t, String entity, UUID id, String action, String note, UUID by) {
        jdbc.update("INSERT INTO ap_qm_history (tenant_id, entity, entity_id, action, note, by_user) VALUES (?,?,?,?,?,?)", t.getValue(), entity, id, action, note, by);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
