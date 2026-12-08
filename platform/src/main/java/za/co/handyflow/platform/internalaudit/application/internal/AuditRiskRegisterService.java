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

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Risk register, control library and the mapping between them (V1098). */
@Service
@RequiredArgsConstructor
public class AuditRiskRegisterService {

    public record RiskRequest(UUID universeEntryId, String title, String description, String category, UUID ownerId,
                              Integer likelihood, Integer impact, Integer residualLikelihood, Integer residualImpact, String status) {}
    public record ControlRequest(String title, String description, String controlType, String nature, String frequency, UUID ownerId, String status) {}
    public record LinkedControl(UUID controlId, String title, String status, String coverage, String lastTestResult) {}
    public record RiskView(UUID id, UUID universeEntryId, String title, String description, String category, UUID ownerId,
                           int likelihood, int impact, int inherentScore, String inherentRating,
                           Integer residualLikelihood, Integer residualImpact, Integer residualScore, String residualRating,
                           String status, int activeControlCount, boolean unmitigated, int provenControlCount, boolean controlsUnproven,
                           List<LinkedControl> controls, Instant updatedAt, LocalDate acceptedUntil, UUID acceptedBy) {}
    public record ControlView(UUID id, String title, String description, String controlType, String nature, String frequency,
                              UUID ownerId, String status, int riskCount, Instant updatedAt, String lastTestResult, LocalDate lastTestedOn, String testStatus,
                              int testCount) {}
    public record ControlTestRequest(String testType, LocalDate testedOn, String result, Integer sampleSize, Integer exceptionsFound, UUID engagementId, String notes) {}
    public record ControlTest(UUID id, UUID controlId, UUID engagementId, String testType, LocalDate testedOn, String result, Integer sampleSize,
                              Integer exceptionsFound, String notes, UUID testedBy, Instant createdAt) {}

    /** The result and date of a control's latest test, as sub-selects over a control row aliased c. */
    private static final String LAST_RESULT = "SELECT t.result FROM audit_control_tests t WHERE t.control_id = c.id ORDER BY t.tested_on DESC, t.created_at DESC LIMIT 1";
    private static final String LAST_DATE = "SELECT t.tested_on FROM audit_control_tests t WHERE t.control_id = c.id ORDER BY t.tested_on DESC, t.created_at DESC LIMIT 1";

    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Johannesburg")); }

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final RiskAcceptanceService acceptances;

    // ── Risks ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<RiskView> risks(TenantId tenant, UUID universeEntryId) {
        List<Object[]> rows = new ArrayList<>();
        String sql = "SELECT id, universe_entry_id, title, description, category, owner_id, likelihood, impact, residual_likelihood, residual_impact, status, updated_at, accepted_until, accepted_by FROM audit_risks WHERE tenant_id = ?"
                + (universeEntryId != null ? " AND universe_entry_id = ?" : "") + " ORDER BY likelihood * impact DESC, title";
        Object[] args = universeEntryId != null ? new Object[]{tenant.getValue(), universeEntryId} : new Object[]{tenant.getValue()};
        jdbc.query(sql, rs -> {
            rows.add(new Object[]{rs.getObject(1), rs.getObject(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6),
                    rs.getInt(7), rs.getInt(8), (Integer) rs.getObject(9), (Integer) rs.getObject(10), rs.getString(11), rs.getTimestamp(12).toInstant(),
                    rs.getDate(13) == null ? null : rs.getDate(13).toLocalDate(), rs.getObject(14)});
        }, args);
        Map<UUID, List<LinkedControl>> links = linksFor(tenant.getValue());
        List<RiskView> out = new ArrayList<>();
        for (Object[] r : rows) out.add(view(r, links.getOrDefault((UUID) r[0], List.of())));
        return out;
    }

    @Transactional
    public RiskView createRisk(TenantId tenant, UUID userId, RiskRequest req) {
        checkRisk(tenant, req, true);
        acceptanceGate("OPEN", req.status());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO audit_risks (id, tenant_id, universe_entry_id, title, description, category, owner_id, likelihood, impact,
                  residual_likelihood, residual_impact, status, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, id, tenant.getValue(), req.universeEntryId(), req.title().trim(), req.description(), orDefault(req.category(), "OPERATIONAL"), req.ownerId(),
                req.likelihood(), req.impact(), req.residualLikelihood(), req.residualImpact(), orDefault(req.status(), "OPEN"), userId);
        RiskView v = riskById(tenant, id);
        trail.record(tenant, "AUDIT_RISK_CREATED", "AUDIT_RISK", id, null, summary(v));
        return v;
    }

    @Transactional
    public RiskView updateRisk(TenantId tenant, UUID id, RiskRequest req) {
        RiskView before = riskById(tenant, id);
        checkRisk(tenant, req, false);
        acceptanceGate(before.status(), req.status());
        jdbc.update("""
                UPDATE audit_risks SET universe_entry_id = ?, title = ?, description = ?, category = ?, owner_id = ?, likelihood = ?, impact = ?,
                  residual_likelihood = ?, residual_impact = ?, status = ?, updated_at = NOW() WHERE tenant_id = ? AND id = ?
                """, req.universeEntryId(), req.title().trim(), req.description(), orDefault(req.category(), "OPERATIONAL"), req.ownerId(),
                req.likelihood(), req.impact(), req.residualLikelihood(), req.residualImpact(), orDefault(req.status(), before.status()), tenant.getValue(), id);
        if ("ACCEPTED".equals(before.status()) && !"ACCEPTED".equals(orDefault(req.status(), before.status()))) acceptances.reopened(tenant, id);
        RiskView after = riskById(tenant, id);
        trail.record(tenant, "AUDIT_RISK_UPDATED", "AUDIT_RISK", id, summary(before), summary(after));
        return after;
    }

    /** A risk becomes ACCEPTED only through an approved acceptance request (V1132). Staying accepted, or leaving it, is allowed. */
    private static void acceptanceGate(String currentStatus, String requestedStatus) {
        if ("ACCEPTED".equals(requestedStatus) && !"ACCEPTED".equals(currentStatus))
            throw new HandyFlowException("A risk is accepted by asking for an acceptance, with a reason and an end date; a different approver decides.",
                    HttpStatus.CONFLICT, RiskAcceptanceRules.REQUIRED_CODE);
    }

    private void checkRisk(TenantId tenant, RiskRequest req, boolean creating) {
        String p = req.title() == null || req.title().isBlank() ? "A title is required." : null;
        if (p == null) p = RiskRegisterRules.riskScoreProblem(req.likelihood(), req.impact(), req.residualLikelihood(), req.residualImpact());
        if (p == null) p = RiskRegisterRules.choiceProblem("Category", RiskRegisterRules.RISK_CATEGORIES, req.category());
        if (p == null) p = RiskRegisterRules.choiceProblem("Status", RiskRegisterRules.RISK_STATUSES, req.status());
        if (p == null && req.universeEntryId() != null && Boolean.FALSE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM audit_universe_entries WHERE tenant_id = ? AND id = ?)", Boolean.class, tenant.getValue(), req.universeEntryId())))
            p = "The audit area was not found.";
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "INVALID_RISK");
    }

    private RiskView riskById(TenantId tenant, UUID id) {
        return risks(tenant, null).stream().filter(r -> r.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditRisk", id.toString()));
    }

    private RiskView view(Object[] r, List<LinkedControl> controls) {
        int l = (Integer) r[6], i = (Integer) r[7];
        Integer rl = (Integer) r[8], ri = (Integer) r[9];
        int inherent = RiskRegisterRules.score(l, i);
        Integer residual = rl == null ? null : RiskRegisterRules.score(rl, ri);
        int active = (int) controls.stream().filter(c -> "ACTIVE".equals(c.status())).count();
        String status = (String) r[10];
        int proven = (int) controls.stream().filter(c -> "ACTIVE".equals(c.status()) && ControlTestRules.shownToWork(c.lastTestResult())).count();
        return new RiskView((UUID) r[0], (UUID) r[1], (String) r[2], (String) r[3], (String) r[4], (UUID) r[5], l, i, inherent,
                RiskRegisterRules.rating(inherent), rl, ri, residual, residual == null ? null : RiskRegisterRules.rating(residual),
                status, active, RiskRegisterRules.unmitigated(inherent, status, active), proven,
                RiskRegisterRules.controlsUnproven(inherent, status, active, proven), controls, (Instant) r[11], (LocalDate) r[12], (UUID) r[13]);
    }

    private Map<UUID, List<LinkedControl>> linksFor(UUID tenant) {
        Map<UUID, List<LinkedControl>> m = new HashMap<>();
        jdbc.query("""
                SELECT rc.risk_id, c.id, c.title, c.status, rc.coverage, (%s) FROM audit_risk_controls rc
                JOIN audit_controls c ON c.id = rc.control_id WHERE rc.tenant_id = ? ORDER BY c.title
                """.formatted(LAST_RESULT), rs -> {
            m.computeIfAbsent((UUID) rs.getObject(1), k -> new ArrayList<>())
                    .add(new LinkedControl((UUID) rs.getObject(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)));
        }, tenant);
        return m;
    }

    private Map<String, Object> summary(RiskView v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", v.title()); m.put("category", v.category()); m.put("status", v.status());
        m.put("likelihood", v.likelihood()); m.put("impact", v.impact()); m.put("inherentRating", v.inherentRating());
        m.put("residualRating", v.residualRating()); m.put("ownerId", v.ownerId()); m.put("universeEntryId", v.universeEntryId());
        return m;
    }

    // ── Controls ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ControlView> controls(TenantId tenant) {
        return jdbc.query("""
                SELECT c.id, c.title, c.description, c.control_type, c.nature, c.frequency, c.owner_id, c.status, c.updated_at,
                  (SELECT COUNT(*) FROM audit_risk_controls rc WHERE rc.control_id = c.id),
                  (%s), (%s),
                  (SELECT COUNT(*) FROM audit_control_tests t WHERE t.control_id = c.id) FROM audit_controls c
                WHERE c.tenant_id = ? ORDER BY c.title
                """.formatted(LAST_RESULT, LAST_DATE), (rs, n) -> {
                    LocalDate last = rs.getDate(12) == null ? null : rs.getDate(12).toLocalDate();
                    return new ControlView((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                            (UUID) rs.getObject(7), rs.getString(8), rs.getInt(10), rs.getTimestamp(9).toInstant(), rs.getString(11), last,
                            ControlTestRules.status(last, today()), rs.getInt(13));
                }, tenant.getValue());
    }

    @Transactional
    public ControlView createControl(TenantId tenant, UUID userId, ControlRequest req) {
        checkControl(req);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO audit_controls (id, tenant_id, title, description, control_type, nature, frequency, owner_id, status, created_by)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """, id, tenant.getValue(), req.title().trim(), req.description(), orDefault(req.controlType(), "PREVENTIVE"), orDefault(req.nature(), "MANUAL"),
                orDefault(req.frequency(), "MONTHLY"), req.ownerId(), orDefault(req.status(), "ACTIVE"), userId);
        ControlView v = controlById(tenant, id);
        trail.record(tenant, "AUDIT_CONTROL_CREATED", "AUDIT_CONTROL", id, null, summary(v));
        return v;
    }

    @Transactional
    public ControlView updateControl(TenantId tenant, UUID id, ControlRequest req) {
        ControlView before = controlById(tenant, id);
        checkControl(req);
        jdbc.update("""
                UPDATE audit_controls SET title = ?, description = ?, control_type = ?, nature = ?, frequency = ?, owner_id = ?, status = ?, updated_at = NOW()
                WHERE tenant_id = ? AND id = ?
                """, req.title().trim(), req.description(), orDefault(req.controlType(), "PREVENTIVE"), orDefault(req.nature(), "MANUAL"),
                orDefault(req.frequency(), "MONTHLY"), req.ownerId(), orDefault(req.status(), before.status()), tenant.getValue(), id);
        ControlView after = controlById(tenant, id);
        trail.record(tenant, "AUDIT_CONTROL_UPDATED", "AUDIT_CONTROL", id, summary(before), summary(after));
        return after;
    }

    private void checkControl(ControlRequest req) {
        String p = req.title() == null || req.title().isBlank() ? "A title is required." : null;
        if (p == null) p = RiskRegisterRules.choiceProblem("Control type", RiskRegisterRules.CONTROL_TYPES, req.controlType());
        if (p == null) p = RiskRegisterRules.choiceProblem("Nature", RiskRegisterRules.CONTROL_NATURES, req.nature());
        if (p == null) p = RiskRegisterRules.choiceProblem("Frequency", RiskRegisterRules.CONTROL_FREQUENCIES, req.frequency());
        if (p == null) p = RiskRegisterRules.choiceProblem("Status", RiskRegisterRules.CONTROL_STATUSES, req.status());
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "INVALID_CONTROL");
    }

    private ControlView controlById(TenantId tenant, UUID id) {
        return controls(tenant).stream().filter(c -> c.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditControl", id.toString()));
    }

    private Map<String, Object> summary(ControlView v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", v.title()); m.put("controlType", v.controlType()); m.put("nature", v.nature());
        m.put("frequency", v.frequency()); m.put("status", v.status()); m.put("ownerId", v.ownerId());
        return m;
    }

    // ── Mapping ──────────────────────────────────────────────────────────────

    @Transactional
    public RiskView link(TenantId tenant, UUID userId, UUID riskId, UUID controlId, String coverage) {
        String p = RiskRegisterRules.choiceProblem("Coverage", RiskRegisterRules.COVERAGES, coverage);
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "INVALID_RISK");
        riskById(tenant, riskId);
        ControlView c = controlById(tenant, controlId);
        if ("RETIRED".equals(c.status()))
            throw new HandyFlowException("A retired control cannot be linked to a risk.", HttpStatus.CONFLICT, "CONTROL_RETIRED");
        jdbc.update("""
                INSERT INTO audit_risk_controls (risk_id, control_id, tenant_id, coverage, linked_by) VALUES (?,?,?,?,?)
                ON CONFLICT (risk_id, control_id) DO UPDATE SET coverage = EXCLUDED.coverage
                """, riskId, controlId, tenant.getValue(), orDefault(coverage, "FULL"), userId);
        trail.record(tenant, "AUDIT_RISK_CONTROL_LINKED", "AUDIT_RISK", riskId, null, Map.of("controlId", controlId, "coverage", orDefault(coverage, "FULL")));
        return riskById(tenant, riskId);
    }

    @Transactional
    public RiskView unlink(TenantId tenant, UUID riskId, UUID controlId) {
        riskById(tenant, riskId);
        int n = jdbc.update("DELETE FROM audit_risk_controls WHERE tenant_id = ? AND risk_id = ? AND control_id = ?", tenant.getValue(), riskId, controlId);
        if (n > 0) trail.record(tenant, "AUDIT_RISK_CONTROL_UNLINKED", "AUDIT_RISK", riskId, Map.of("controlId", controlId), null);
        return riskById(tenant, riskId);
    }

    // ── Control tests (V1130) ────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ControlTest> tests(TenantId tenant, UUID controlId) {
        controlById(tenant, controlId);
        return jdbc.query("""
                SELECT id, control_id, engagement_id, test_type, tested_on, result, sample_size, exceptions_found, notes, tested_by, created_at
                FROM audit_control_tests WHERE tenant_id = ? AND control_id = ? ORDER BY tested_on DESC, created_at DESC
                """, (rs, n) -> new ControlTest((UUID) rs.getObject(1), (UUID) rs.getObject(2), (UUID) rs.getObject(3), rs.getString(4), rs.getDate(5).toLocalDate(),
                rs.getString(6), (Integer) rs.getObject(7), (Integer) rs.getObject(8), rs.getString(9), (UUID) rs.getObject(10), rs.getTimestamp(11).toInstant()),
                tenant.getValue(), controlId);
    }

    @Transactional
    public ControlTest recordTest(TenantId tenant, UUID userId, UUID controlId, ControlTestRequest req) {
        ControlView c = controlById(tenant, controlId);
        String problem = ControlTestRules.problem(c.status(), req.testType(), req.result(), req.testedOn(), req.sampleSize(), req.exceptionsFound(), req.notes(), today());
        if (problem == null && req.engagementId() != null && Boolean.FALSE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM audit_engagements WHERE tenant_id = ? AND id = ?)", Boolean.class, tenant.getValue(), req.engagementId())))
            problem = "The engagement was not found.";
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, ControlTestRules.INVALID_CODE);
        UUID id = UUID.randomUUID();
        String notes = req.notes() == null || req.notes().isBlank() ? null : req.notes().trim();
        jdbc.update("""
                INSERT INTO audit_control_tests (id, tenant_id, control_id, engagement_id, test_type, tested_on, result, sample_size, exceptions_found, notes, tested_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """, id, tenant.getValue(), controlId, req.engagementId(), req.testType(), req.testedOn(), req.result(), req.sampleSize(), req.exceptionsFound(), notes, userId);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("controlTitle", c.title()); after.put("testType", req.testType()); after.put("result", req.result()); after.put("testedOn", req.testedOn().toString());
        if (c.lastTestResult() != null) after.put("previousResult", c.lastTestResult());
        trail.record(tenant, "AUDIT_CONTROL_TESTED", "AUDIT_CONTROL", controlId, null, after);
        return tests(tenant, controlId).stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow();
    }

    private static String orDefault(String v, String d) { return v == null || v.isBlank() ? d : v; }
}
