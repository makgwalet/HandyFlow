package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.documents.application.DocumentsFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cutover and rollback (G6, third part). Cutting a file over makes downloads and integrity checks read its bytes from the Documents service instead of the database
 * (see {@link WorkpaperContentSource}). Only verified files can be cut over, and each is read back once more first. The database copy is left exactly as it is, so
 * rolling back is only a status change and takes effect at once. Pilot on one engagement by passing its id.
 */
@Service
@RequiredArgsConstructor
public class AuditDocumentCutoverService {
    private static final Logger log = LoggerFactory.getLogger(AuditDocumentCutoverService.class);

    public record CutoverResult(int cutOver, int heldBack) {}

    private final JdbcTemplate jdbc;
    private final DocumentsFacade documents;
    private final AuditTrailFacade trail;

    public CutoverResult cutover(TenantId tenant, UUID engagementId, int limit, UUID by) {
        UUID t = tenant.getValue();
        int lim = Math.max(1, Math.min(limit, 100));
        List<Map<String, Object>> items = jdbc.queryForList("SELECT id, document_id, document_version_no, source_sha256 FROM audit_document_migration_items WHERE tenant_id = ? AND status = 'VERIFIED' AND (?::uuid IS NULL OR engagement_id = ?) ORDER BY workpaper_id, version_number LIMIT ?",
                t, engagementId, engagementId, lim);
        int done = 0, held = 0;
        for (Map<String, Object> it : items) {
            UUID id = (UUID) it.get("id");
            String problem = recheck((UUID) it.get("document_id"), (Integer) it.get("document_version_no"), (String) it.get("source_sha256"), tenant, by);
            if (problem != null) {
                jdbc.update("UPDATE audit_document_migration_items SET reason = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'VERIFIED'", "Not cut over: " + problem, t, id);
                held++;
                continue;
            }
            int n = jdbc.update("UPDATE audit_document_migration_items SET status = 'CUTOVER', reason = NULL, cutover_at = now(), updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'VERIFIED'", t, id);
            done += n;
        }
        if (!items.isEmpty()) trail.record(tenant, "AUDIT_DOCUMENT_CUTOVER", "AUDIT_DOCUMENT_MIGRATION", t, Map.of(), Map.of("cutOver", done, "heldBack", held, "engagement", String.valueOf(engagementId)));
        return new CutoverResult(done, held);
    }

    /** Reads the copy once more and compares it with the reference taken from the source. Returns what is wrong, or null. */
    private String recheck(UUID documentId, Integer versionNo, String expected, TenantId tenant, UUID by) {
        try {
            byte[] bytes = documents.download(tenant, documentId, versionNo, by).content();
            String sha = EvidenceFingerprint.sha256Hex(bytes);
            return expected != null && expected.equalsIgnoreCase(sha) ? null : "the copy no longer matches the source checksum.";
        } catch (RuntimeException e) {
            log.warn("Cutover re-check could not read document {}: {}", documentId, e.toString());
            return "the copy could not be read from the Documents service.";
        }
    }

    /** Puts cut-over files back to reading from the database. The copies stay in Documents, still verified. Optionally only one engagement's. */
    public int rollback(TenantId tenant, UUID engagementId, UUID by) {
        UUID t = tenant.getValue();
        int n = jdbc.update("UPDATE audit_document_migration_items SET status = 'VERIFIED', cutover_at = NULL, updated_at = now() WHERE tenant_id = ? AND status = 'CUTOVER' AND legacy_released_at IS NULL AND (?::uuid IS NULL OR engagement_id = ?)", t, engagementId, engagementId);
        trail.record(tenant, "AUDIT_DOCUMENT_ROLLBACK", "AUDIT_DOCUMENT_MIGRATION", t, Map.of(), Map.of("rolledBack", n, "engagement", String.valueOf(engagementId)));
        return n;
    }

    public void rollbackItem(TenantId tenant, UUID id, UUID by) {
        UUID t = tenant.getValue();
        List<String> s = jdbc.queryForList("SELECT status FROM audit_document_migration_items WHERE tenant_id = ? AND id = ?", String.class, t, id);
        if (s.isEmpty()) throw new ResourceNotFoundException("Migration item", id.toString());
        if (jdbc.queryForObject("SELECT legacy_released_at IS NOT NULL FROM audit_document_migration_items WHERE tenant_id = ? AND id = ?", Boolean.class, t, id))
            throw new HandyFlowException("The database copy of this file has been released, so it cannot be rolled back until it is restored from Documents.", HttpStatus.CONFLICT, "AUDIT_DOCUMENT_MIGRATION_INVALID");
        if (!DocumentMigrationRules.moveAllowed(s.get(0), "VERIFIED") || !"CUTOVER".equals(s.get(0)))
            throw new HandyFlowException("Only a file that has been cut over can be rolled back.", HttpStatus.BAD_REQUEST, "AUDIT_DOCUMENT_MIGRATION_INVALID");
        jdbc.update("UPDATE audit_document_migration_items SET status = 'VERIFIED', cutover_at = NULL, updated_at = now() WHERE tenant_id = ? AND id = ?", t, id);
        trail.record(tenant, "AUDIT_DOCUMENT_ROLLBACK", "AUDIT_DOCUMENT_MIGRATION_ITEM", id, Map.of("status", "CUTOVER"), Map.of("status", "VERIFIED"));
    }
}
