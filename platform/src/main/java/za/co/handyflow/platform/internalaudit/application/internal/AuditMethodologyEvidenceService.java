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

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Which workpaper files show that an engagement met each methodology requirement (V1149). A pointer only: a person still records the outcome. */
@Service
@RequiredArgsConstructor
public class AuditMethodologyEvidenceService {
    public record EvidenceRow(UUID itemId, UUID workpaperId, String fileName, String reviewStatus, boolean deleted, String linkedBy, String linkedAt) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final AuditRetentionService retention;

    private String engagementStatus(UUID t, UUID engagementId) {
        return jdbc.queryForList("SELECT status FROM audit_engagements WHERE tenant_id = ? AND id = ?", String.class, t, engagementId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditEngagement", engagementId.toString()));
    }

    @Transactional(readOnly = true)
    public List<EvidenceRow> list(TenantId tenant, UUID engagementId) {
        return jdbc.query("""
                SELECT e.item_id, e.workpaper_id, w.file_name, w.review_status, w.deleted_at IS NOT NULL,
                       COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown'), e.linked_at::text
                  FROM audit_methodology_evidence e JOIN audit_workpaper_files w ON w.id = e.workpaper_id LEFT JOIN users u ON u.id = e.linked_by
                 WHERE e.tenant_id = ? AND e.engagement_id = ? ORDER BY e.linked_at""",
                (rs, i) -> new EvidenceRow((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getString(6), rs.getString(7)), tenant.getValue(), engagementId);
    }

    @Transactional
    public List<EvidenceRow> link(TenantId tenant, UUID engagementId, UUID itemId, UUID workpaperId, UUID by) {
        UUID t = tenant.getValue();
        String status = engagementStatus(t, engagementId);
        List<UUID> pin = jdbc.queryForList("SELECT version_id FROM audit_engagement_methodology WHERE tenant_id = ? AND engagement_id = ?", UUID.class, t, engagementId);
        boolean itemIn = !pin.isEmpty() && !jdbc.queryForList("SELECT 1 FROM audit_methodology_items WHERE id = ? AND version_id = ?", Integer.class, itemId, pin.get(0)).isEmpty();
        List<Map<String, Object>> wp = jdbc.queryForList("SELECT engagement_id, deleted_at IS NOT NULL AS deleted FROM audit_workpaper_files WHERE tenant_id = ? AND id = ?", t, workpaperId);
        if (wp.isEmpty()) throw new ResourceNotFoundException("AuditWorkpaperFile", workpaperId.toString());
        boolean sameEngagement = engagementId.equals(wp.get(0).get("engagement_id"));
        boolean already = !jdbc.queryForList("SELECT 1 FROM audit_methodology_evidence WHERE engagement_id = ? AND item_id = ? AND workpaper_id = ?", Integer.class, engagementId, itemId, workpaperId).isEmpty();
        int count = jdbc.queryForObject("SELECT count(*) FROM audit_methodology_evidence WHERE engagement_id = ? AND item_id = ?", Integer.class, engagementId, itemId);
        String problem = MethodologyEvidenceRules.linkProblem(status, !pin.isEmpty(), itemIn, sameEngagement, Boolean.TRUE.equals(wp.get(0).get("deleted")), already, count);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, MethodologyEvidenceRules.STATE_CODE);
        jdbc.update("INSERT INTO audit_methodology_evidence (engagement_id, item_id, workpaper_id, tenant_id, linked_by) VALUES (?, ?, ?, ?, ?)", engagementId, itemId, workpaperId, t, by);
        trail.record(tenant, "AUDIT_METHODOLOGY_EVIDENCE_LINKED", "AUDIT_ENGAGEMENT", engagementId, null, Map.of("itemId", itemId.toString(), "workpaperId", workpaperId.toString()));
        return list(tenant, engagementId);
    }

    @Transactional
    public List<EvidenceRow> unlink(TenantId tenant, UUID engagementId, UUID itemId, UUID workpaperId, UUID by) {
        UUID t = tenant.getValue();
        String problem = MethodologyEvidenceRules.unlinkProblem(engagementStatus(t, engagementId));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, MethodologyEvidenceRules.STATE_CODE);
        retention.requireNotHeld(t, engagementId);
        int n = jdbc.update("DELETE FROM audit_methodology_evidence WHERE tenant_id = ? AND engagement_id = ? AND item_id = ? AND workpaper_id = ?", t, engagementId, itemId, workpaperId);
        if (n > 0) trail.record(tenant, "AUDIT_METHODOLOGY_EVIDENCE_UNLINKED", "AUDIT_ENGAGEMENT", engagementId, Map.of("itemId", itemId.toString(), "workpaperId", workpaperId.toString()), null);
        return list(tenant, engagementId);
    }
}
