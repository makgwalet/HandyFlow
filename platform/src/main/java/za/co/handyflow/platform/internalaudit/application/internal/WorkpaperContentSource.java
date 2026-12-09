package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.documents.application.DocumentsFacade;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Where the bytes of a workpaper file come from. Files not cut over (and every file before the move starts) are served from the database exactly as before.
 * A cut-over file is served from the Documents service, but only if what comes back matches the checksum taken from the source; otherwise the database copy,
 * which stays until cleanup, is served and the fallback is logged, so a problem in Documents never stops anyone from getting their evidence.
 * Callers have already passed the permission and engagement checks; a Documents id is never given out, only the bytes.
 */
@Component
@RequiredArgsConstructor
public class WorkpaperContentSource {
    private static final Logger log = LoggerFactory.getLogger(WorkpaperContentSource.class);

    private final JdbcTemplate jdbc;
    private final DocumentsFacade documents;
    private final AuditWorkpaperAccessLog accessLog;
    private final AuditTrailFacade trail;

    /** The file's bytes. {@code databaseBase64} is the stored content of the row. Throws IllegalArgumentException when the database copy is needed and cannot be decoded. */
    public byte[] read(TenantId tenant, UUID fileId, UUID userId, String databaseBase64) {
        List<Map<String, Object>> cut = jdbc.queryForList("SELECT document_id, document_version_no, source_sha256 FROM audit_document_migration_items WHERE tenant_id = ? AND source_file_id = ? AND status = 'CUTOVER'", tenant.getValue(), fileId);
        if (cut.isEmpty()) return Base64.getDecoder().decode(databaseBase64);
        Map<String, Object> m = cut.get(0);
        byte[] fromDocuments = null; String sha = null;
        try {
            fromDocuments = documents.download(tenant, (UUID) m.get("document_id"), (Integer) m.get("document_version_no"), userId).content();
            sha = EvidenceFingerprint.sha256Hex(fromDocuments);
        } catch (RuntimeException e) {
            log.warn("Workpaper file {} could not be read from Documents: {}", fileId, e.toString());
        }
        String from = DocumentMigrationRules.readFrom(true, sha, (String) m.get("source_sha256"));
        if (DocumentMigrationRules.FROM_DOCUMENTS.equals(from)) return fromDocuments;
        accessLog.record(tenant.getValue(), fileId, userId, "FALLBACK_TO_DATABASE", sha);
        trail.record(tenant, "AUDIT_DOCUMENT_CUTOVER_FALLBACK", "WORKPAPER", fileId, Map.of("expected", String.valueOf(m.get("source_sha256"))), Map.of("documentsSha256", String.valueOf(sha)));
        return Base64.getDecoder().decode(databaseBase64);
    }
}
