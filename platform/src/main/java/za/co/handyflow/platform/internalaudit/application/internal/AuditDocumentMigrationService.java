package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentMigrationRules.Facts;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentMigrationRules.Verdict;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Moving workpaper file bytes into the Documents service (G6). This first part is discovery and mapping only: it lists every stored file version,
 * works out which the Documents service will take, and records that. It copies nothing and never changes audit_workpaper_files.
 */
@Service
@RequiredArgsConstructor
public class AuditDocumentMigrationService {

    public record Item(UUID id, UUID engagementId, UUID workpaperId, UUID sourceFileId, int versionNumber, String fileName, boolean sourceDeleted, Long sizeBytes, String status, String reason) {}
    public record DiscoveryResult(int discovered, int pending, int needsReview, boolean more) {}
    public record Overview(Map<String, Integer> byStatus, int total, int percentDone, int needsAttention, int lineages, int fallbacksLast7Days, List<Item> attention, String note) {}

    static final String NOTE = "Stored files are only ever read by this process. Files the Documents service will not take are held for review, never forced through. Cut-over files fall back to the database copy if Documents cannot give back the same bytes; a fallback count above zero means look at it.";

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    /** Looks at stored file versions not yet known to the migration, up to {@code limit}, and records where each starts. Safe to repeat: known files are skipped. */
    @Transactional
    public DiscoveryResult discover(TenantId tenant, int limit, UUID by) {
        UUID t = tenant.getValue();
        int lim = Math.max(1, Math.min(limit, 500));
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT f.id, f.engagement_id, f.folder_id, f.file_name, f.version_number, f.mime_type, f.content_sha256, f.deleted_at IS NOT NULL AS deleted, f.updated_at,
                       (f.file_content_base64 IS NOT NULL AND f.file_content_base64 <> '') AS has_content, COALESCE(length(f.file_content_base64), 0) AS len
                  FROM audit_workpaper_files f
                 WHERE f.tenant_id = ? AND NOT EXISTS (SELECT 1 FROM audit_document_migration_items i WHERE i.source_file_id = f.id)
                 ORDER BY f.created_at, f.id LIMIT ?""", t, lim + 1);
        boolean more = rows.size() > lim;
        int pending = 0, review = 0, n = 0;
        for (Map<String, Object> r : rows.subList(0, Math.min(rows.size(), lim))) {
            UUID id = (UUID) r.get("id");
            String fileName = (String) r.get("file_name");
            boolean hasContent = Boolean.TRUE.equals(r.get("has_content"));
            boolean decodable = false; long size = 0; String actual = null; String sniffed = null;
            if (hasContent) {
                String b64 = jdbc.queryForObject("SELECT file_content_base64 FROM audit_workpaper_files WHERE id = ?", String.class, id);
                try {
                    byte[] bytes = Base64.getDecoder().decode(b64);
                    decodable = true; size = bytes.length; actual = EvidenceFingerprint.sha256Hex(bytes);
                    sniffed = DocumentMigrationRules.sniff(java.util.Arrays.copyOf(bytes, Math.min(bytes.length, 16)), fileName);
                } catch (IllegalArgumentException e) { decodable = false; }
            }
            Verdict v = DocumentMigrationRules.classify(new Facts(hasContent, decodable, size, sniffed, (String) r.get("content_sha256"), actual), fileName);
            UUID lineage = jdbc.queryForObject("SELECT id FROM audit_workpaper_files WHERE tenant_id = ? AND folder_id = ? AND file_name = ? ORDER BY version_number, created_at, id LIMIT 1",
                    UUID.class, t, r.get("folder_id"), fileName);
            int inserted = jdbc.update("""
                    INSERT INTO audit_document_migration_items (tenant_id, engagement_id, workpaper_id, source_file_id, version_number, file_name, source_deleted, source_content_type,
                        source_size_bytes, source_sha256, recorded_sha256, source_updated_at, status, reason)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING""",
                    t, r.get("engagement_id"), lineage, id, r.get("version_number"), fileName, r.get("deleted"), r.get("mime_type"), decodable ? size : null, actual, r.get("content_sha256"),
                    r.get("updated_at"), v.status(), v.reason());
            if (inserted > 0) { n++; if ("PENDING".equals(v.status())) pending++; else review++; }
        }
        if (n > 0) trail.record(tenant, "AUDIT_DOCUMENT_MIGRATION_DISCOVERED", "AUDIT_DOCUMENT_MIGRATION", t, Map.of(), Map.of("discovered", n, "pending", pending, "needsReview", review));
        return new DiscoveryResult(n, pending, review, more);
    }

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenant) {
        UUID t = tenant.getValue();
        Map<String, Integer> by = new LinkedHashMap<>();
        for (String s : List.of("PENDING", "COPYING", "COPIED", "VERIFIED", "CUTOVER", "FAILED", "VERIFICATION_FAILED", "MANUAL_REVIEW_REQUIRED", "EXCLUDED")) by.put(s, 0);
        jdbc.query("SELECT status, count(*) FROM audit_document_migration_items WHERE tenant_id = ? GROUP BY 1", rs -> { by.put(rs.getString(1), rs.getInt(2)); }, t);
        int total = by.values().stream().mapToInt(Integer::intValue).sum();
        int attention = DocumentMigrationRules.NEEDS_ATTENTION.stream().mapToInt(s -> by.getOrDefault(s, 0)).sum();
        int lineages = jdbc.queryForObject("SELECT count(DISTINCT workpaper_id) FROM audit_document_migration_items WHERE tenant_id = ?", Integer.class, t);
        int fallbacks = jdbc.queryForObject("SELECT count(*) FROM audit_workpaper_access_log WHERE tenant_id = ? AND action = 'FALLBACK_TO_DATABASE' AND at > now() - interval '7 days'", Integer.class, t);
        List<Item> items = jdbc.query("""
                SELECT id, engagement_id, workpaper_id, source_file_id, version_number, file_name, source_deleted, source_size_bytes, status, reason FROM audit_document_migration_items
                 WHERE tenant_id = ? AND status IN ('FAILED', 'VERIFICATION_FAILED', 'MANUAL_REVIEW_REQUIRED') ORDER BY lower(file_name), version_number LIMIT 200""", (rs, i) -> item(rs), t);
        return new Overview(by, total, DocumentMigrationRules.percentDone(by), attention, lineages, fallbacks, items, NOTE);
    }

    /** Takes an item out of the migration, with a reason, for example a file that is meant to stay as it is. The stored file is untouched. */
    @Transactional
    public void exclude(TenantId tenant, UUID id, String reason, UUID by) {
        if (reason == null || reason.isBlank()) throw bad("A reason is needed to leave a file out of the move.");
        String status = statusOf(tenant.getValue(), id);
        if (!DocumentMigrationRules.moveAllowed(status, "EXCLUDED")) throw bad("A file that is " + status + " cannot be left out of the move now.");
        jdbc.update("UPDATE audit_document_migration_items SET status = 'EXCLUDED', reason = ?, excluded_by = ?, excluded_at = now(), updated_at = now() WHERE tenant_id = ? AND id = ?", reason.trim(), by, tenant.getValue(), id);
        trail.record(tenant, "AUDIT_DOCUMENT_MIGRATION_EXCLUDED", "AUDIT_DOCUMENT_MIGRATION_ITEM", id, Map.of("status", status), Map.of("status", "EXCLUDED", "reason", reason.trim()));
    }

    /** Puts an excluded item back to pending. */
    @Transactional
    public void include(TenantId tenant, UUID id, UUID by) {
        String status = statusOf(tenant.getValue(), id);
        if (!DocumentMigrationRules.moveAllowed(status, "PENDING") || !"EXCLUDED".equals(status)) throw bad("Only a file that was left out can be put back.");
        jdbc.update("UPDATE audit_document_migration_items SET status = 'PENDING', reason = NULL, excluded_by = NULL, excluded_at = NULL, updated_at = now() WHERE tenant_id = ? AND id = ?", tenant.getValue(), id);
        trail.record(tenant, "AUDIT_DOCUMENT_MIGRATION_INCLUDED", "AUDIT_DOCUMENT_MIGRATION_ITEM", id, Map.of("status", status), Map.of("status", "PENDING"));
    }

    private String statusOf(UUID t, UUID id) {
        List<String> s = jdbc.queryForList("SELECT status FROM audit_document_migration_items WHERE tenant_id = ? AND id = ?", String.class, t, id);
        if (s.isEmpty()) throw new ResourceNotFoundException("Migration item", id.toString());
        return s.get(0);
    }

    private static Item item(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Item((UUID) rs.getObject(1), (UUID) rs.getObject(2), (UUID) rs.getObject(3), (UUID) rs.getObject(4), rs.getInt(5), rs.getString(6), rs.getBoolean(7),
                (Long) rs.getObject(8), rs.getString(9), rs.getString(10));
    }

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "AUDIT_DOCUMENT_MIGRATION_INVALID"); }
}
