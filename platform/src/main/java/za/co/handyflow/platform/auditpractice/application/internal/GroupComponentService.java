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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The components of a group engagement, with the firm's written instruction to each and the response. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class GroupComponentService {

    public record Row(UUID id, String ref, String name, String kind, UUID linkedEngagementId, String linkedReference, String linkedStatus, LocalDate linkedReportIssued, String auditorName,
                      String scope, BigDecimal componentMateriality, String note, String status, String withdrawnReason, String instructionText, LocalDate instructedOn,
                      LocalDate responseReceivedOn, String responseNote) {}
    public record Overview(List<Row> components, BigDecimal groupOverallMateriality) {}
    public record Body(String name, String kind, UUID linkedEngagementId, String auditorName, String scope, BigDecimal componentMateriality, String note) {}
    public record InstructBody(String text, LocalDate instructedOn) {}
    public record ResponseBody(LocalDate receivedOn, String note) {}
    public record ReasonBody(String reason) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        status(t, engagementId);
        List<BigDecimal> mat = jdbc.query("SELECT overall FROM ap_materiality WHERE tenant_id = ? AND engagement_id = ? AND approved_by IS NOT NULL ORDER BY version DESC LIMIT 1",
                (rs, i) -> rs.getBigDecimal(1), t.getValue(), engagementId);
        List<Row> rows = jdbc.query("SELECT c.id, c.seq, c.name, c.kind, c.linked_engagement_id, e.reference, e.status, "
                        + "(SELECT p.issued_on FROM ap_reports p WHERE p.tenant_id = c.tenant_id AND p.engagement_id = c.linked_engagement_id AND p.status = 'ISSUED'), "
                        + "c.auditor_name, c.scope, c.component_materiality, c.note, c.status, c.withdrawn_reason, c.instruction_text, c.instructed_on, c.response_received_on, c.response_note "
                        + "FROM ap_group_components c LEFT JOIN ap_engagements e ON e.id = c.linked_engagement_id AND e.tenant_id = c.tenant_id WHERE c.tenant_id = ? AND c.engagement_id = ? ORDER BY c.seq",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), String.format("COMP-%02d", rs.getInt(2)), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7),
                        rs.getObject(8, LocalDate.class), rs.getString(9), rs.getString(10), rs.getBigDecimal(11), rs.getString(12), rs.getString(13), rs.getString(14), rs.getString(15),
                        rs.getObject(16, LocalDate.class), rs.getObject(17, LocalDate.class), rs.getString(18)), t.getValue(), engagementId);
        return new Overview(rows, mat.isEmpty() ? null : mat.get(0));
    }

    @Transactional
    public Overview create(TenantId t, UUID engagementId, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(GroupComponentRules.bodyProblem(b.name(), b.kind(), b.linkedEngagementId(), engagementId, b.auditorName(), b.scope(), b.componentMateriality()));
        linked(t, b);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-component:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_group_components WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO ap_group_components (id, tenant_id, engagement_id, seq, name, kind, linked_engagement_id, auditor_name, scope, component_materiality, note, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    id, t.getValue(), engagementId, next, b.name().trim(), b.kind(), "INTERNAL".equals(b.kind()) ? b.linkedEngagementId() : null, "EXTERNAL".equals(b.kind()) ? b.auditorName().trim() : null,
                    b.scope(), b.componentMateriality(), blank(b.note()), by);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("That engagement is already a component of this group", HttpStatus.CONFLICT, "CONFLICT");
        }
        log(t, id, "ADDED", null, by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview edit(TenantId t, UUID engagementId, UUID id, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Object[] c = one(t, engagementId, id);
        bad(GroupComponentRules.editProblem((String) c[0], (LocalDate) c[1]));
        bad(GroupComponentRules.bodyProblem(b.name(), b.kind(), b.linkedEngagementId(), engagementId, b.auditorName(), b.scope(), b.componentMateriality()));
        linked(t, b);
        try {
            jdbc.update("UPDATE ap_group_components SET name = ?, kind = ?, linked_engagement_id = ?, auditor_name = ?, scope = ?, component_materiality = ?, note = ? WHERE tenant_id = ? AND id = ?",
                    b.name().trim(), b.kind(), "INTERNAL".equals(b.kind()) ? b.linkedEngagementId() : null, "EXTERNAL".equals(b.kind()) ? b.auditorName().trim() : null, b.scope(), b.componentMateriality(), blank(b.note()), t.getValue(), id);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("That engagement is already a component of this group", HttpStatus.CONFLICT, "CONFLICT");
        }
        log(t, id, "EDITED", null, by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview instruct(TenantId t, UUID engagementId, UUID id, InstructBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Object[] c = one(t, engagementId, id);
        bad(GroupComponentRules.instructProblem((String) c[0], (LocalDate) c[1], b.text(), b.instructedOn(), LocalDate.now()));
        jdbc.update("UPDATE ap_group_components SET instruction_text = ?, instructed_on = ? WHERE tenant_id = ? AND id = ?", b.text().trim(), b.instructedOn(), t.getValue(), id);
        log(t, id, "INSTRUCTED", null, by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview respond(TenantId t, UUID engagementId, UUID id, ResponseBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Object[] c = one(t, engagementId, id);
        bad(GroupComponentRules.responseProblem((String) c[0], (LocalDate) c[1], (LocalDate) c[2], b.receivedOn(), b.note(), LocalDate.now()));
        jdbc.update("UPDATE ap_group_components SET response_received_on = ?, response_note = ? WHERE tenant_id = ? AND id = ?", b.receivedOn(), b.note().trim(), t.getValue(), id);
        log(t, id, "RESPONDED", null, by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview withdraw(TenantId t, UUID engagementId, UUID id, String reason, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Object[] c = one(t, engagementId, id);
        bad(GroupComponentRules.withdrawProblem((String) c[0], reason));
        jdbc.update("UPDATE ap_group_components SET status = 'WITHDRAWN', withdrawn_reason = ? WHERE tenant_id = ? AND id = ?", reason.trim(), t.getValue(), id);
        log(t, id, "WITHDRAWN", reason.trim(), by);
        return overview(t, engagementId);
    }

    /** An internal component must be one of the firm's own engagements. */
    private void linked(TenantId t, Body b) {
        if (!"INTERNAL".equals(b.kind())) return;
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_engagements WHERE tenant_id = ? AND id = ?", Integer.class, t.getValue(), b.linkedEngagementId());
        if (n == null || n == 0) throw new HandyFlowException("That engagement is not one of the firm's", HttpStatus.BAD_REQUEST, "INVALID");
    }

    /** status, instructed_on, response_received_on. */
    private Object[] one(TenantId t, UUID engagementId, UUID id) {
        List<Object[]> l = jdbc.query("SELECT status, instructed_on, response_received_on FROM ap_group_components WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, LocalDate.class), rs.getObject(3, LocalDate.class)}, t.getValue(), engagementId, id);
        if (l.isEmpty()) throw new ResourceNotFoundException("Component", id.toString());
        return l.get(0);
    }

    private void log(TenantId t, UUID id, String action, String note, UUID by) {
        jdbc.update("INSERT INTO ap_group_component_history (tenant_id, component_id, action, note, by_user) VALUES (?,?,?,?,?)", t.getValue(), id, action, note, by);
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
