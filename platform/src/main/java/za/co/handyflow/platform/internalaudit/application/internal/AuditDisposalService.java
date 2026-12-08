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
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Decisions to dispose of the records of engagements past retention (V1151). Records who asked and who approved; deletes nothing. */
@Service
@RequiredArgsConstructor
public class AuditDisposalService {

    public record Decision(UUID id, UUID engagementId, String engagementName, String status, String reason, String requestedBy, Instant requestedAt,
                           String decidedBy, Instant decidedAt, String decisionNote, boolean heldNow) {}

    static final String NOTICE = "An approval is a record that a person agreed the records may be disposed of. Nothing is deleted by this module; disposal is carried out outside it, and a legal hold placed afterwards shows here.";

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final AuditRetentionService retention;

    @Transactional(readOnly = true)
    public List<Decision> list(TenantId tenant) {
        UUID t = tenant.getValue();
        return jdbc.query("""
                SELECT d.id, d.engagement_id, e.name, d.status, d.reason, COALESCE(NULLIF(trim(coalesce(ru.first_name,'') || ' ' || coalesce(ru.last_name,'')), ''), 'Unknown'), d.requested_at,
                       COALESCE(NULLIF(trim(coalesce(du.first_name,'') || ' ' || coalesce(du.last_name,'')), ''), CASE WHEN d.decided_by IS NULL THEN NULL ELSE 'Unknown' END), d.decided_at, d.decision_note,
                       EXISTS (SELECT 1 FROM audit_legal_holds h WHERE h.tenant_id = d.tenant_id AND h.released_at IS NULL AND (h.engagement_id IS NULL OR h.engagement_id = d.engagement_id))
                  FROM audit_disposal_decisions d JOIN audit_engagements e ON e.id = d.engagement_id
                  LEFT JOIN users ru ON ru.id = d.requested_by LEFT JOIN users du ON du.id = d.decided_by
                 WHERE d.tenant_id = ? ORDER BY (d.status = 'REQUESTED') DESC, d.requested_at DESC""",
                (rs, i) -> new Decision((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant(),
                        rs.getString(8), rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant(), rs.getString(10), rs.getBoolean(11)), t);
    }

    @Transactional
    public List<Decision> request(TenantId tenant, UUID engagementId, String reason, UUID by, LocalDate today) {
        UUID t = tenant.getValue();
        String state = retention.register(tenant, today).engagements().stream().filter(r -> r.engagementId().equals(engagementId)).map(r -> r.state()).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditEngagement", String.valueOf(engagementId)));
        boolean open = count(t, engagementId, "REQUESTED") > 0, approved = count(t, engagementId, "APPROVED") > 0;
        String problem = DisposalRules.requestProblem(state, open, approved, reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, DisposalRules.CODE);
        UUID id = jdbc.queryForObject("INSERT INTO audit_disposal_decisions (tenant_id, engagement_id, reason, requested_by) VALUES (?,?,?,?) RETURNING id", UUID.class, t, engagementId, reason.trim(), by);
        trail.record(tenant, "AUDIT_DISPOSAL_REQUESTED", "AUDIT_ENGAGEMENT", engagementId, null, Map.of("decisionId", id.toString(), "reason", reason.trim()));
        return list(tenant);
    }

    @Transactional
    public List<Decision> decide(TenantId tenant, UUID decisionId, boolean approve, String note, UUID by) {
        UUID t = tenant.getValue();
        var rows = jdbc.queryForList("SELECT status, requested_by, engagement_id FROM audit_disposal_decisions WHERE tenant_id = ? AND id = ? FOR UPDATE", t, decisionId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("AuditDisposalDecision", decisionId.toString());
        var r = rows.get(0);
        UUID engagementId = (UUID) r.get("engagement_id");
        boolean held = retention.activeHoldReason(t, engagementId) != null;
        boolean same = by != null && by.equals(r.get("requested_by"));
        String problem = DisposalRules.decideProblem((String) r.get("status"), approve, same, note, held);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, DisposalRules.CODE);
        jdbc.update("UPDATE audit_disposal_decisions SET status = ?, decided_by = ?, decided_at = now(), decision_note = ? WHERE id = ?", approve ? "APPROVED" : "REJECTED", by, note == null ? null : note.trim(), decisionId);
        trail.record(tenant, approve ? "AUDIT_DISPOSAL_APPROVED" : "AUDIT_DISPOSAL_REJECTED", "AUDIT_ENGAGEMENT", engagementId, null,
                Map.of("decisionId", decisionId.toString(), "selfApproved", same && approve));
        return list(tenant);
    }

    @Transactional
    public List<Decision> withdraw(TenantId tenant, UUID decisionId, UUID by) {
        UUID t = tenant.getValue();
        var rows = jdbc.queryForList("SELECT status, requested_by, engagement_id FROM audit_disposal_decisions WHERE tenant_id = ? AND id = ? FOR UPDATE", t, decisionId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("AuditDisposalDecision", decisionId.toString());
        var r = rows.get(0);
        String problem = DisposalRules.withdrawProblem((String) r.get("status"), by != null && by.equals(r.get("requested_by")));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, DisposalRules.CODE);
        jdbc.update("UPDATE audit_disposal_decisions SET status = 'WITHDRAWN', decided_by = ?, decided_at = now() WHERE id = ?", by, decisionId);
        trail.record(tenant, "AUDIT_DISPOSAL_WITHDRAWN", "AUDIT_ENGAGEMENT", (UUID) r.get("engagement_id"), null, Map.of("decisionId", decisionId.toString()));
        return list(tenant);
    }

    private int count(UUID t, UUID engagementId, String status) {
        return jdbc.queryForObject("SELECT count(*) FROM audit_disposal_decisions WHERE tenant_id = ? AND engagement_id = ? AND status = ?", Integer.class, t, engagementId, status);
    }
}
