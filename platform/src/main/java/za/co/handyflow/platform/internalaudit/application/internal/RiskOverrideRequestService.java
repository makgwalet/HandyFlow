package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Kind;
import za.co.handyflow.platform.internalaudit.domain.model.RiskAssessment;
import za.co.handyflow.platform.internalaudit.domain.repository.RiskAssessmentRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Requests to change an area's risk level after its plan is approved, and their approval, rejection or withdrawal (V1128). */
@Service
@RequiredArgsConstructor
public class RiskOverrideRequestService {

    public record OverrideRequest(UUID id, UUID riskAssessmentId, UUID universeEntryId, String areaName, String fromRisk, String requestedRisk,
                                  String reason, UUID requestedBy, Instant requestedAt, String status, UUID decidedBy, Instant decidedAt,
                                  String decisionNote, boolean separationWaived) {}

    private static final String SELECT = """
            SELECT q.id, q.risk_assessment_id, r.universe_entry_id, u.name, q.from_risk, q.requested_risk, q.reason, q.requested_by, q.requested_at,
                   q.status, q.decided_by, q.decided_at, q.decision_note, q.separation_waived
            FROM audit_risk_override_requests q
            JOIN audit_risk_assessments r ON r.id = q.risk_assessment_id
            JOIN audit_universe_entries u ON u.id = r.universe_entry_id
            """;

    private final JdbcTemplate jdbc;
    private final RiskAssessmentRepository risks;
    private final AuditTrailFacade trail;
    private final AuditApprovalNotifier notifier;

    private static OverrideRequest map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new OverrideRequest((UUID) rs.getObject(1), (UUID) rs.getObject(2), (UUID) rs.getObject(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getString(7), (UUID) rs.getObject(8), rs.getTimestamp(9).toInstant(), rs.getString(10), (UUID) rs.getObject(11),
                rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toInstant(), rs.getString(13), rs.getBoolean(14));
    }

    @Transactional(readOnly = true)
    public List<OverrideRequest> forAssessment(TenantId tenant, UUID riskAssessmentId) {
        assessment(tenant, riskAssessmentId);
        return jdbc.query(SELECT + " WHERE q.tenant_id = ? AND q.risk_assessment_id = ? ORDER BY q.requested_at DESC", RiskOverrideRequestService::map,
                tenant.getValue(), riskAssessmentId);
    }

    @Transactional(readOnly = true)
    public List<OverrideRequest> pending(TenantId tenant) {
        return jdbc.query(SELECT + " WHERE q.tenant_id = ? AND q.status = 'PENDING' ORDER BY q.requested_at", RiskOverrideRequestService::map, tenant.getValue());
    }

    @Transactional
    public OverrideRequest request(TenantId tenant, UUID riskAssessmentId, String requestedRisk, String reason, UUID userId) {
        RiskAssessment r = assessment(tenant, riskAssessmentId);
        String problem = OverrideRequestRules.requestProblem(r.getFinalAuditRisk(), requestedRisk, reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, OverrideRequestRules.INVALID_CODE);
        Boolean pending = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM audit_risk_override_requests WHERE risk_assessment_id = ? AND status = 'PENDING')",
                Boolean.class, riskAssessmentId);
        if (Boolean.TRUE.equals(pending))
            throw new HandyFlowException("A change for this assessment is already waiting for a decision.", HttpStatus.CONFLICT, "OVERRIDE_PENDING");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO audit_risk_override_requests (id, tenant_id, risk_assessment_id, from_risk, requested_risk, reason, requested_by)
                VALUES (?,?,?,?,?,?,?)
                """, id, tenant.getValue(), riskAssessmentId, r.getFinalAuditRisk(), requestedRisk, reason.trim(), userId);
        trail.record(tenant, "AUDIT_RISK_OVERRIDE_REQUESTED", "RISK_ASSESSMENT", riskAssessmentId, Map.of("finalAuditRisk", r.getFinalAuditRisk()),
                Map.of("requestedRisk", requestedRisk, "reason", reason.trim()));
        notifier.requested(tenant, Kind.RISK_RATING, id, userId, "Change an area's risk from " + r.getFinalAuditRisk() + " to " + requestedRisk, reason, false);
        return get(tenant, id);
    }

    @Transactional
    public OverrideRequest approve(TenantId tenant, UUID requestId, String note, UUID approver) {
        OverrideRequest q = pendingOne(tenant, requestId);
        var decision = OverrideRequestRules.approval(q.requestedBy(), approver, note);
        if (!decision.allowed()) throw new HandyFlowException(decision.message(), HttpStatus.CONFLICT, decision.code());
        RiskAssessment r = assessment(tenant, q.riskAssessmentId());
        if (!q.fromRisk().equals(r.getFinalAuditRisk()))
            throw new HandyFlowException("The rating changed after this request was made (it was " + q.fromRisk() + ", it is now " + r.getFinalAuditRisk()
                    + "). Reject it and ask again.", HttpStatus.CONFLICT, "STALE_REQUEST");
        String before = r.getFinalAuditRisk();
        r.override(q.requestedRisk(), q.reason(), approver);
        risks.save(r);
        decide(requestId, "APPROVED", approver, note, decision.waived());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("finalAuditRisk", r.getFinalAuditRisk()); after.put("reason", q.reason());
        after.put("requestedBy", String.valueOf(q.requestedBy())); after.put("requestId", requestId.toString()); after.put("inApprovedPlan", true);
        trail.record(tenant, "AUDIT_RISK_OVERRIDDEN", "RISK_ASSESSMENT", r.getId(), Map.of("finalAuditRisk", before, "systemCalculatedRisk", r.getSystemCalculatedRisk()), after);
        if (decision.waived())
            trail.record(tenant, "AUDIT_RISK_OVERRIDE_SEPARATION_WAIVED", "RISK_ASSESSMENT", r.getId(), null, Map.of("reason", note.trim(), "by", String.valueOf(approver)));
        notifier.decided(tenant, Kind.RISK_RATING, requestId, q.requestedBy(), approver, q.areaName() + ": risk changed from " + before + " to " + q.requestedRisk(), true, note);
        return get(tenant, requestId);
    }

    @Transactional
    public OverrideRequest reject(TenantId tenant, UUID requestId, String note, UUID userId) {
        OverrideRequest q = pendingOne(tenant, requestId);
        String problem = OverrideRequestRules.rejectProblem(note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, OverrideRequestRules.INVALID_CODE);
        decide(requestId, "REJECTED", userId, note, false);
        trail.record(tenant, "AUDIT_RISK_OVERRIDE_REJECTED", "RISK_ASSESSMENT", q.riskAssessmentId(), Map.of("requestedRisk", q.requestedRisk()), Map.of("note", note.trim()));
        notifier.decided(tenant, Kind.RISK_RATING, requestId, q.requestedBy(), userId, q.areaName() + ": the change to " + q.requestedRisk() + " was declined", false, note);
        return get(tenant, requestId);
    }

    /** The person who asked can take the request back while it is waiting. */
    @Transactional
    public OverrideRequest withdraw(TenantId tenant, UUID requestId, UUID userId) {
        OverrideRequest q = pendingOne(tenant, requestId);
        if (userId == null || !userId.equals(q.requestedBy()))
            throw new HandyFlowException("Only the person who asked for the change can withdraw it.", HttpStatus.FORBIDDEN, "NOT_REQUESTER");
        decide(requestId, "WITHDRAWN", userId, null, false);
        trail.record(tenant, "AUDIT_RISK_OVERRIDE_WITHDRAWN", "RISK_ASSESSMENT", q.riskAssessmentId(), null, Map.of("requestedRisk", q.requestedRisk()));
        return get(tenant, requestId);
    }

    private void decide(UUID id, String status, UUID by, String note, boolean waived) {
        jdbc.update("UPDATE audit_risk_override_requests SET status = ?, decided_by = ?, decided_at = now(), decision_note = ?, separation_waived = ? WHERE id = ?",
                status, by, note == null || note.isBlank() ? null : note.trim(), waived, id);
    }

    private OverrideRequest get(TenantId tenant, UUID id) {
        return jdbc.query(SELECT + " WHERE q.tenant_id = ? AND q.id = ?", RiskOverrideRequestService::map, tenant.getValue(), id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditRiskOverrideRequest", id.toString()));
    }

    private OverrideRequest pendingOne(TenantId tenant, UUID id) {
        OverrideRequest q = get(tenant, id);
        if (!"PENDING".equals(q.status()))
            throw new HandyFlowException("This request has already been " + q.status().toLowerCase() + ".", HttpStatus.CONFLICT, "INVALID_STATUS");
        return q;
    }

    private RiskAssessment assessment(TenantId tenant, UUID id) {
        return risks.findByTenantAndId(tenant.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("RiskAssessment", id.toString()));
    }
}
