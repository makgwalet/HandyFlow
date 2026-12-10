package za.co.handyflow.platform.auditpractice.application.internal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The firm's own transparency report: its text, and the firm's figures captured when it is approved. Every query is limited to the firm. */
@Service("auditPracticeTransparencyService")
@RequiredArgsConstructor
public class TransparencyService {

    public record Report(UUID id, int version, String periodLabel, String body, String status, JsonNode figures, LocalDate publishedOn) {}
    public record Body(String periodLabel, String body) {}
    public record PublishBody(LocalDate publishedOn) {}
    public record ReasonBody(String reason) {}

    private final JdbcTemplate jdbc;
    private final InspectionService inspection;
    private final ObjectMapper mapper;

    @Transactional(readOnly = true)
    public List<Report> list(TenantId t) {
        return jdbc.query("SELECT id, version, period_label, body, status, figures::text, published_on FROM ap_transparency_reports WHERE tenant_id = ? ORDER BY version DESC",
                (rs, i) -> new Report(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), parse(rs.getString(6)), rs.getObject(7, LocalDate.class)), t.getValue());
    }

    @Transactional
    public List<Report> create(TenantId t, Body b, UUID by) {
        bad(TransparencyRules.bodyProblem(b.periodLabel(), b.body()));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-transparency");
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM ap_transparency_reports WHERE tenant_id = ?", Integer.class, t.getValue());
        try {
            jdbc.update("INSERT INTO ap_transparency_reports (tenant_id, version, period_label, body, created_by) VALUES (?,?,?,?,?)", t.getValue(), next, b.periodLabel().trim(), b.body().trim(), by);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("A transparency report is already in progress; publish it or remove the draft first", HttpStatus.CONFLICT, "CONFLICT");
        }
        return list(t);
    }

    @Transactional
    public List<Report> edit(TenantId t, UUID id, Body b) {
        bad(TransparencyRules.editProblem((String) one(t, id)[0]));
        bad(TransparencyRules.bodyProblem(b.periodLabel(), b.body()));
        jdbc.update("UPDATE ap_transparency_reports SET period_label = ?, body = ? WHERE tenant_id = ? AND id = ?", b.periodLabel().trim(), b.body().trim(), t.getValue(), id);
        return list(t);
    }

    @Transactional
    public List<Report> remove(TenantId t, UUID id) {
        bad(TransparencyRules.editProblem((String) one(t, id)[0]));
        jdbc.update("DELETE FROM ap_transparency_reports WHERE tenant_id = ? AND id = ? AND status = 'DRAFT'", t.getValue(), id);
        return list(t);
    }

    /** Approving captures the firm's figures at that moment, so they stay with the text. */
    @Transactional
    public List<Report> approve(TenantId t, UUID id, UUID by) {
        Object[] r = one(t, id);
        List<String> roles = jdbc.query("SELECT role FROM ap_members WHERE tenant_id = ? AND user_id = ? AND active", (rs, i) -> rs.getString(1), t.getValue(), by);
        bad(TransparencyRules.approveProblem((String) r[0], r[1], by, roles));
        jdbc.update("UPDATE ap_transparency_reports SET status = 'APPROVED', figures = ?::jsonb, approved_by = ?, approved_at = now() WHERE tenant_id = ? AND id = ?", figuresJson(t), by, t.getValue(), id);
        return list(t);
    }

    @Transactional
    public List<Report> withdraw(TenantId t, UUID id, String reason) {
        bad(TransparencyRules.withdrawProblem((String) one(t, id)[0], reason));
        jdbc.update("UPDATE ap_transparency_reports SET status = 'DRAFT', figures = NULL, approved_by = NULL, approved_at = NULL WHERE tenant_id = ? AND id = ?", t.getValue(), id);
        return list(t);
    }

    @Transactional
    public List<Report> publish(TenantId t, UUID id, LocalDate on, UUID by) {
        bad(TransparencyRules.publishProblem((String) one(t, id)[0], on, LocalDate.now()));
        jdbc.update("UPDATE ap_transparency_reports SET status = 'SUPERSEDED' WHERE tenant_id = ? AND status = 'PUBLISHED'", t.getValue());
        jdbc.update("UPDATE ap_transparency_reports SET status = 'PUBLISHED', published_on = ?, published_by = ? WHERE tenant_id = ? AND id = ?", on, by, t.getValue(), id);
        return list(t);
    }

    private String figuresJson(TenantId t) {
        InspectionService.Overview o = inspection.overview(t);
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("capturedOn", LocalDate.now().toString());
        Map<String, Long> byStatus = new LinkedHashMap<>();
        o.engagements().forEach(e -> byStatus.merge(e.status(), 1L, Long::sum));
        f.put("engagementsByStatus", byStatus);
        f.put("reportsIssued", o.engagements().stream().filter(e -> e.reportIssued() != null).mapToInt(e -> 1).sum());
        f.put("engagementsWithQualityReviewSignedOff", o.engagements().stream().filter(InspectionService.EngagementRow::qualityReviewSignedOff).mapToInt(e -> 1).sum());
        f.put("quality", o.firm());
        try {
            return mapper.writeValueAsString(f);
        } catch (JsonProcessingException e) {
            throw new HandyFlowException("Could not capture the firm's figures", HttpStatus.INTERNAL_SERVER_ERROR, "ERROR");
        }
    }

    private JsonNode parse(String json) {
        if (json == null) return null;
        try {
            return mapper.readTree(json);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    /** status, created_by. */
    private Object[] one(TenantId t, UUID id) {
        List<Object[]> l = jdbc.query("SELECT status, created_by FROM ap_transparency_reports WHERE tenant_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class)}, t.getValue(), id);
        if (l.isEmpty()) throw new ResourceNotFoundException("Transparency report", id.toString());
        return l.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
