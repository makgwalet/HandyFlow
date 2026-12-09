package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Materiality (a new version for each revision, approved by a second person) and the risk register of an engagement. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class PlanningService {

    public record Materiality(UUID id, int version, String benchmark, BigDecimal benchmarkAmount, BigDecimal benchmarkPct, BigDecimal overall, BigDecimal performancePct,
                              BigDecimal performance, BigDecimal trivialPct, BigDecimal trivial, String rationale, UUID setBy, OffsetDateTime setAt, UUID approvedBy, OffsetDateTime approvedAt) {}
    public record NewMateriality(String benchmark, BigDecimal benchmarkAmount, BigDecimal benchmarkPct, BigDecimal performancePct, BigDecimal trivialPct, String rationale) {}
    public record Risk(UUID id, String area, String assertion, String inherentRisk, String controlRisk, String suggestedLevel, String finalLevel, String overrideReason,
                       boolean significant, boolean fraudRisk, String response, OffsetDateTime updatedAt) {}
    public record RiskBody(String area, String assertion, String inherentRisk, String controlRisk, String finalLevel, String overrideReason, Boolean significant, Boolean fraudRisk, String response) {}
    public record RiskEvent(UUID riskId, String action, String area, String suggestedLevel, String finalLevel, String overrideReason, boolean significant, boolean fraudRisk, UUID byUser, OffsetDateTime at) {}

    private final JdbcTemplate jdbc;

    // ---- materiality ----

    private static final String MAT_COLS = "id, version, benchmark, benchmark_amount, benchmark_pct, overall, performance_pct, performance, trivial_pct, trivial, rationale, set_by, set_at, approved_by, approved_at";

    /** All versions, newest first; the first is the one in force. */
    @Transactional(readOnly = true)
    public List<Materiality> materiality(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query("SELECT " + MAT_COLS + " FROM ap_materiality WHERE tenant_id = ? AND engagement_id = ? ORDER BY version DESC",
                (rs, i) -> new Materiality(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7),
                        rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getString(11), rs.getObject(12, UUID.class), rs.getObject(13, OffsetDateTime.class),
                        rs.getObject(14, UUID.class), rs.getObject(15, OffsetDateTime.class)), t.getValue(), engagementId);
    }

    @Transactional
    public List<Materiality> setMateriality(TenantId t, UUID engagementId, NewMateriality n, UUID by) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        bad(PlanningRules.materialityProblem(n.benchmark(), n.benchmarkAmount(), n.benchmarkPct(), n.performancePct(), n.trivialPct(), n.rationale()));
        PlanningRules.Computed c = PlanningRules.compute(n.benchmarkAmount(), n.benchmarkPct(), n.performancePct(), n.trivialPct());
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-materiality:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM ap_materiality WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        jdbc.update("INSERT INTO ap_materiality (tenant_id, engagement_id, version, benchmark, benchmark_amount, benchmark_pct, overall, performance_pct, performance, trivial_pct, trivial, rationale, set_by) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", t.getValue(), engagementId, next, n.benchmark(), n.benchmarkAmount(), n.benchmarkPct(), c.overall(), n.performancePct(), c.performance(),
                n.trivialPct(), c.trivial(), n.rationale().trim(), by);
        return materiality(t, engagementId);
    }

    @Transactional
    public List<Materiality> approveMateriality(TenantId t, UUID engagementId, UUID id, UUID by) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        List<Materiality> rows = jdbc.query("SELECT " + MAT_COLS + " FROM ap_materiality WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Materiality(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7),
                        rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getString(11), rs.getObject(12, UUID.class), rs.getObject(13, OffsetDateTime.class),
                        rs.getObject(14, UUID.class), rs.getObject(15, OffsetDateTime.class)), t.getValue(), engagementId, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Materiality", id.toString());
        Materiality m = rows.get(0);
        bad(PlanningRules.materialityApprovalProblem(m.approvedBy() != null, m.setBy(), by, firmRoles(t, by)));
        jdbc.update("UPDATE ap_materiality SET approved_by = ?, approved_at = now() WHERE tenant_id = ? AND id = ? AND approved_by IS NULL", by, t.getValue(), id);
        return materiality(t, engagementId);
    }

    // ---- risks ----

    private static final String RISK_COLS = "id, area, assertion, inherent_risk, control_risk, suggested_level, final_level, override_reason, significant, fraud_risk, response, updated_at";

    @Transactional(readOnly = true)
    public List<Risk> risks(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query("SELECT " + RISK_COLS + " FROM ap_risks WHERE tenant_id = ? AND engagement_id = ? ORDER BY "
                        + "CASE final_level WHEN 'HIGH' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END, area",
                (rs, i) -> new Risk(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                        rs.getBoolean(9), rs.getBoolean(10), rs.getString(11), rs.getObject(12, OffsetDateTime.class)), t.getValue(), engagementId);
    }

    @Transactional
    public List<Risk> addRisk(TenantId t, UUID engagementId, RiskBody b, UUID by) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        bad(PlanningRules.riskProblem(b.area(), b.assertion(), b.inherentRisk(), b.controlRisk(), b.finalLevel(), b.overrideReason(), b.response()));
        String suggested = PlanningRules.suggested(b.inherentRisk(), b.controlRisk());
        String fin = PlanningRules.effective(b.inherentRisk(), b.controlRisk(), b.finalLevel());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_risks (id, tenant_id, engagement_id, area, assertion, inherent_risk, control_risk, suggested_level, final_level, override_reason, significant, fraud_risk, response, created_by, updated_by) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", id, t.getValue(), engagementId, b.area().trim(), blank(b.assertion()), b.inherentRisk(), b.controlRisk(), suggested, fin,
                suggested.equals(fin) ? null : b.overrideReason().trim(), Boolean.TRUE.equals(b.significant()), Boolean.TRUE.equals(b.fraudRisk()), blank(b.response()), by, by);
        event(t, engagementId, id, "ADDED", by);
        return risks(t, engagementId);
    }

    @Transactional
    public List<Risk> changeRisk(TenantId t, UUID engagementId, UUID riskId, RiskBody b, UUID by) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        exists(t, engagementId, riskId);
        bad(PlanningRules.riskProblem(b.area(), b.assertion(), b.inherentRisk(), b.controlRisk(), b.finalLevel(), b.overrideReason(), b.response()));
        String suggested = PlanningRules.suggested(b.inherentRisk(), b.controlRisk());
        String fin = PlanningRules.effective(b.inherentRisk(), b.controlRisk(), b.finalLevel());
        jdbc.update("UPDATE ap_risks SET area = ?, assertion = ?, inherent_risk = ?, control_risk = ?, suggested_level = ?, final_level = ?, override_reason = ?, significant = ?, fraud_risk = ?, response = ?, "
                        + "updated_by = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?", b.area().trim(), blank(b.assertion()), b.inherentRisk(), b.controlRisk(), suggested, fin,
                suggested.equals(fin) ? null : b.overrideReason().trim(), Boolean.TRUE.equals(b.significant()), Boolean.TRUE.equals(b.fraudRisk()), blank(b.response()), by, t.getValue(), engagementId, riskId);
        event(t, engagementId, riskId, "CHANGED", by);
        return risks(t, engagementId);
    }

    /** Removing a risk keeps its last state in the history. */
    @Transactional
    public List<Risk> removeRisk(TenantId t, UUID engagementId, UUID riskId, UUID by) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        exists(t, engagementId, riskId);
        event(t, engagementId, riskId, "REMOVED", by);
        jdbc.update("DELETE FROM ap_risks WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, riskId);
        return risks(t, engagementId);
    }

    @Transactional(readOnly = true)
    public List<RiskEvent> riskHistory(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query("SELECT risk_id, action, area, suggested_level, final_level, override_reason, significant, fraud_risk, by_user, at FROM ap_risk_history "
                        + "WHERE tenant_id = ? AND engagement_id = ? ORDER BY at DESC, id",
                (rs, i) -> new RiskEvent(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7), rs.getBoolean(8),
                        rs.getObject(9, UUID.class), rs.getObject(10, OffsetDateTime.class)), t.getValue(), engagementId);
    }

    // ---- helpers ----

    private void event(TenantId t, UUID engagementId, UUID riskId, String action, UUID by) {
        jdbc.update("INSERT INTO ap_risk_history (tenant_id, engagement_id, risk_id, action, area, suggested_level, final_level, override_reason, significant, fraud_risk, by_user) "
                        + "SELECT tenant_id, engagement_id, id, ?, area, suggested_level, final_level, override_reason, significant, fraud_risk, ? FROM ap_risks WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                action, by, t.getValue(), engagementId, riskId);
    }

    private void exists(TenantId t, UUID engagementId, UUID riskId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_risks WHERE tenant_id = ? AND engagement_id = ? AND id = ?", Integer.class, t.getValue(), engagementId, riskId);
        if (n == null || n == 0) throw new ResourceNotFoundException("Risk", riskId.toString());
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private List<String> firmRoles(TenantId t, UUID user) {
        return jdbc.query("SELECT role FROM ap_members WHERE tenant_id = ? AND user_id = ? AND active", (rs, i) -> rs.getString(1), t.getValue(), user);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
