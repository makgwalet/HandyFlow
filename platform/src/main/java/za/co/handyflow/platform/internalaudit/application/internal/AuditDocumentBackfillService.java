package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.documents.application.DocumentsFacade;
import za.co.handyflow.platform.documents.application.DocumentsFacade.DocumentInfo;
import za.co.handyflow.platform.documents.application.DocumentsFacade.FileUpload;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentMigrationRules.Candidate;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentMigrationRules.Stored;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentMigrationRules.Verdict;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/**
 * Backfill and verification (G6, second part): copies stored workpaper file versions into the Documents service and checks the copies.
 * One Documents document per file lineage, one Documents version per stored version, in version order. The source rows are only read, never changed or removed,
 * and nothing reads from Documents yet (cutover is a later step), so this changes nothing anyone sees.
 */
@Service
@RequiredArgsConstructor
public class AuditDocumentBackfillService {
    private static final Logger log = LoggerFactory.getLogger(AuditDocumentBackfillService.class);
    public static final String OWNER_TYPE = "AUDIT_WORKPAPER";
    public static final String CATEGORY = "WORKPAPER";

    public record BatchResult(int attempted, int copied, int heldForReview, int failed, int blocked) {}
    public record VerifyResult(int checked, int verified, int failed) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final DocumentsFacade documents;
    private final AuditTrailFacade trail;

    // ---- copying -------------------------------------------------------------------------------------------------------------------------------

    public BatchResult copyBatch(TenantId tenant, int limit, UUID by) {
        UUID t = tenant.getValue();
        int lim = Math.max(1, Math.min(limit, 100));
        List<UUID> workpapers = jdbc.queryForList("SELECT DISTINCT workpaper_id FROM audit_document_migration_items WHERE tenant_id = ? AND status = 'PENDING' ORDER BY workpaper_id LIMIT ?", UUID.class, t, lim);
        int attempted = 0, copied = 0, review = 0, failed = 0, blocked = 0;
        for (UUID wp : workpapers) {
            if (attempted >= lim) break;
            // One lineage at a time, in version order, stopping at the first thing that is in the way.
            while (attempted < lim) {
                List<Map<String, Object>> items = jdbc.queryForList("SELECT id, status FROM audit_document_migration_items WHERE tenant_id = ? AND workpaper_id = ? ORDER BY version_number, id", t, wp);
                int next = DocumentMigrationRules.nextToCopy(items.stream().map(m -> new Candidate((String) m.get("status"))).toList());
                if (next < 0) { if (items.stream().anyMatch(m -> "PENDING".equals(m.get("status")))) blocked++; break; }
                UUID id = (UUID) items.get(next).get("id");
                attempted++;
                String outcome = copyOne(tenant, id, by);
                if ("COPIED".equals(outcome)) copied++; else if ("MANUAL_REVIEW_REQUIRED".equals(outcome)) { review++; break; } else if ("FAILED".equals(outcome)) { failed++; break; } else break;
            }
        }
        if (attempted > 0) trail.record(tenant, "AUDIT_DOCUMENT_MIGRATION_COPIED", "AUDIT_DOCUMENT_MIGRATION", t, Map.of(), Map.of("attempted", attempted, "copied", copied, "review", review, "failed", failed));
        return new BatchResult(attempted, copied, review, failed, blocked);
    }

    /** Copies one item. The claim is its own step so two runs cannot take the same item; the copy and its record are one transaction, so a Documents entry never exists without the item saying so. */
    String copyOne(TenantId tenant, UUID itemId, UUID by) {
        UUID t = tenant.getValue();
        int claimed = jdbc.update("UPDATE audit_document_migration_items SET status = 'COPYING', attempts = attempts + 1, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'PENDING'", t, itemId);
        if (claimed == 0) return "SKIPPED";
        try {
            return tx.execute(s -> doCopy(tenant, itemId, by));
        } catch (IllegalArgumentException e) {
            settle(t, itemId, "MANUAL_REVIEW_REQUIRED", "The Documents service did not accept the file: " + e.getMessage());
            return "MANUAL_REVIEW_REQUIRED";
        } catch (RuntimeException e) {
            log.warn("Workpaper file copy failed for item {}: {}", itemId, e.toString());
            settle(t, itemId, "FAILED", "The copy did not complete: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()) + ". It can be tried again.");
            return "FAILED";
        }
    }

    private String doCopy(TenantId tenant, UUID itemId, UUID by) {
        UUID t = tenant.getValue();
        Map<String, Object> it = jdbc.queryForMap("SELECT workpaper_id, source_file_id, version_number, file_name, source_sha256, source_content_type FROM audit_document_migration_items WHERE tenant_id = ? AND id = ?", t, itemId);
        UUID wp = (UUID) it.get("workpaper_id"), src = (UUID) it.get("source_file_id");
        String b64 = jdbc.queryForObject("SELECT file_content_base64 FROM audit_workpaper_files WHERE tenant_id = ? AND id = ?", String.class, t, src);
        byte[] bytes = Base64.getDecoder().decode(b64);
        if (!EvidenceFingerprint.sha256Hex(bytes).equalsIgnoreCase((String) it.get("source_sha256"))) {
            held(t, itemId, "The source file has changed since it was discovered. Look at it before it is copied.");
            return "MANUAL_REVIEW_REQUIRED";
        }
        String type = DocumentMigrationRules.sniff(Arrays.copyOf(bytes, Math.min(bytes.length, 16)), (String) it.get("file_name"));
        FileUpload file = new FileUpload((String) it.get("file_name"), type, bytes);
        String note = "Workpaper version " + it.get("version_number") + " (stored file " + src + "), moved from the database.";
        List<UUID> known = jdbc.queryForList("SELECT document_id FROM audit_document_migration_items WHERE tenant_id = ? AND workpaper_id = ? AND document_id IS NOT NULL ORDER BY version_number LIMIT 1", UUID.class, t, wp);
        DocumentInfo info;
        if (known.isEmpty()) {
            if (!documents.list(tenant, OWNER_TYPE, wp, true).isEmpty()) {
                held(t, itemId, "A Documents entry already exists for this file but the move has no record of it. Check it before copying.");
                return "MANUAL_REVIEW_REQUIRED";
            }
            info = documents.upload(tenant, OWNER_TYPE, wp, CATEGORY, (String) it.get("file_name"), "Workpaper file moved from the Internal Audit database. " + note, null, file, by);
        } else {
            info = documents.addVersion(tenant, known.get(0), file, note, null, by);
        }
        var v = info.current();
        jdbc.update("""
                UPDATE audit_document_migration_items SET status = 'COPIED', reason = NULL, document_id = ?, document_version_no = ?, destination_sha256 = ?, destination_size_bytes = ?,
                       destination_content_type = ?, destination_stored_at = now(), copied_at = now(), updated_at = now() WHERE tenant_id = ? AND id = ?""",
                info.id(), info.currentVersion(), v == null ? null : v.sha256(), v == null ? null : v.sizeBytes(), v == null ? null : v.contentType(), t, itemId);
        return "COPIED";
    }

    private void held(UUID t, UUID id, String reason) {
        jdbc.update("UPDATE audit_document_migration_items SET status = 'MANUAL_REVIEW_REQUIRED', reason = ?, updated_at = now() WHERE tenant_id = ? AND id = ?", reason, t, id);
    }

    private void settle(UUID t, UUID id, String status, String reason) {
        jdbc.update("UPDATE audit_document_migration_items SET status = ?, reason = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'COPYING'", status, reason, t, id);
    }

    // ---- verification --------------------------------------------------------------------------------------------------------------------------

    /** Reads each copied item back from the Documents service and compares checksum, size and type with the source as it is now. */
    public VerifyResult verifyBatch(TenantId tenant, int limit, UUID by) {
        UUID t = tenant.getValue();
        int lim = Math.max(1, Math.min(limit, 100));
        List<Map<String, Object>> items = jdbc.queryForList("SELECT id, source_file_id, file_name, source_size_bytes, source_sha256, document_id, document_version_no FROM audit_document_migration_items WHERE tenant_id = ? AND status = 'COPIED' ORDER BY copied_at, id LIMIT ?", t, lim);
        int ok = 0, bad = 0;
        for (Map<String, Object> it : items) {
            UUID id = (UUID) it.get("id");
            Verdict v;
            try {
                String b64 = jdbc.queryForObject("SELECT file_content_base64 FROM audit_workpaper_files WHERE tenant_id = ? AND id = ?", String.class, t, it.get("source_file_id"));
                byte[] src = Base64.getDecoder().decode(b64);
                String srcSha = EvidenceFingerprint.sha256Hex(src);
                Stored stored = null;
                try {
                    var d = documents.download(tenant, (UUID) it.get("document_id"), (Integer) it.get("document_version_no"), by);
                    stored = new Stored(d.content().length, d.contentType(), EvidenceFingerprint.sha256Hex(d.content()));
                } catch (RuntimeException e) { log.warn("Verification read-back failed for item {}: {}", id, e.toString()); }
                v = DocumentMigrationRules.verify((String) it.get("source_sha256"), src.length, DocumentMigrationRules.sniff(Arrays.copyOf(src, Math.min(src.length, 16)), (String) it.get("file_name")), srcSha, stored);
            } catch (RuntimeException e) {
                v = new Verdict("VERIFICATION_FAILED", "The source file could not be read for the check: " + e.getMessage());
            }
            jdbc.update("UPDATE audit_document_migration_items SET status = ?, reason = ?, verified_at = CASE WHEN ? = 'VERIFIED' THEN now() ELSE NULL END, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'COPIED'",
                    v.status(), v.reason(), v.status(), t, id);
            if ("VERIFIED".equals(v.status())) ok++; else bad++;
        }
        if (!items.isEmpty()) trail.record(tenant, "AUDIT_DOCUMENT_MIGRATION_VERIFIED", "AUDIT_DOCUMENT_MIGRATION", t, Map.of(), Map.of("checked", items.size(), "verified", ok, "failed", bad));
        return new VerifyResult(items.size(), ok, bad);
    }

    // ---- dealing with trouble ------------------------------------------------------------------------------------------------------------------

    /** Failed items go back to pending; a failed check goes back to be checked again (the copy is not repeated); held items go back to pending once someone has looked. */
    public void retry(TenantId tenant, UUID id, UUID by) {
        UUID t = tenant.getValue();
        List<String> s = jdbc.queryForList("SELECT status FROM audit_document_migration_items WHERE tenant_id = ? AND id = ?", String.class, t, id);
        if (s.isEmpty()) throw new ResourceNotFoundException("Migration item", id.toString());
        String from = s.get(0);
        String to = "VERIFICATION_FAILED".equals(from) ? "COPIED" : "PENDING";
        if (!DocumentMigrationRules.moveAllowed(from, to)) throw new HandyFlowException("A file that is " + from + " cannot be tried again.", HttpStatus.BAD_REQUEST, "AUDIT_DOCUMENT_MIGRATION_INVALID");
        jdbc.update("UPDATE audit_document_migration_items SET status = ?, reason = NULL, updated_at = now() WHERE tenant_id = ? AND id = ?", to, t, id);
        trail.record(tenant, "AUDIT_DOCUMENT_MIGRATION_RETRIED", "AUDIT_DOCUMENT_MIGRATION_ITEM", id, Map.of("status", from), Map.of("status", to));
    }

    /** Items stuck in COPYING for over fifteen minutes (a run that stopped) go back to pending. The copy and its record are one transaction, so nothing half done is left in Documents. */
    public int recover(TenantId tenant) {
        int n = jdbc.update("UPDATE audit_document_migration_items SET status = 'PENDING', reason = 'A copy that stopped part way was put back.', updated_at = now() WHERE tenant_id = ? AND status = 'COPYING' AND updated_at < now() - interval '15 minutes'", tenant.getValue());
        if (n > 0) trail.record(tenant, "AUDIT_DOCUMENT_MIGRATION_RECOVERED", "AUDIT_DOCUMENT_MIGRATION", tenant.getValue(), Map.of(), Map.of("items", n));
        return n;
    }
}
