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
import za.co.handyflow.platform.internalaudit.application.internal.DocumentCleanupRules.Gate;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.*;

/**
 * Cleanup (G6, last part): releasing the old database copy of workpaper files once they live in the Documents service.
 * Nothing here runs by itself. A file is only released when every condition in {@link DocumentCleanupRules} is met, it has been cut over for the whole
 * rollback period, and Documents gives back exactly the bytes the source had. Excluded files are never released. A released file can be restored from Documents.
 */
@Service
@RequiredArgsConstructor
public class AuditDocumentCleanupService {
    private static final Logger log = LoggerFactory.getLogger(AuditDocumentCleanupService.class);

    public record Readiness(boolean ready, List<String> blockers, Map<String, GateView> gates, int cutOver, int eligibleNow, int inRollbackPeriod, int released, int rollbackDays, String note) {}
    public record GateView(Instant at, UUID by, String note) {}
    public record TestResult(int tested, int failed, boolean recorded, List<String> problems) {}
    public record ReleaseResult(int released, int held) {}

    private final JdbcTemplate jdbc;
    private final DocumentsFacade documents;
    private final AuditTrailFacade trail;
    private final TransactionTemplate tx;

    public Readiness readiness(TenantId tenant, UUID runner) {
        UUID t = tenant.getValue();
        Map<String, Gate> gates = new LinkedHashMap<>();
        Map<String, GateView> views = new LinkedHashMap<>();
        jdbc.query("SELECT gate, confirmed_by, confirmed_at, note FROM audit_document_cleanup_gates WHERE tenant_id = ?", rs -> {
            Instant at = rs.getTimestamp("confirmed_at").toInstant();
            gates.put(rs.getString("gate"), new Gate(at, (UUID) rs.getObject("confirmed_by")));
            views.put(rs.getString("gate"), new GateView(at, (UUID) rs.getObject("confirmed_by"), rs.getString("note")));
        }, t);
        int unresolved = count("SELECT count(*) FROM audit_document_migration_items WHERE tenant_id = ? AND status NOT IN ('CUTOVER', 'EXCLUDED')", t);
        int undiscovered = count("SELECT count(*) FROM audit_workpaper_files f WHERE f.tenant_id = ? AND f.file_content_base64 IS NOT NULL AND f.file_content_base64 <> '' AND NOT EXISTS (SELECT 1 FROM audit_document_migration_items i WHERE i.source_file_id = f.id)", t);
        int fallbacks = count("SELECT count(*) FROM audit_workpaper_access_log WHERE tenant_id = ? AND action IN ('FALLBACK_TO_DATABASE', 'DOCUMENT_UNAVAILABLE') AND at > now() - interval '7 days'", t);
        List<String> blockers = DocumentCleanupRules.blockers(unresolved, undiscovered, fallbacks, gates, Instant.now(), runner);
        int cut = count("SELECT count(*) FROM audit_document_migration_items WHERE tenant_id = ? AND status = 'CUTOVER' AND legacy_released_at IS NULL", t);
        int eligible = jdbc.queryForObject("SELECT count(*) FROM audit_document_migration_items WHERE tenant_id = ? AND status = 'CUTOVER' AND legacy_released_at IS NULL AND cutover_at <= now() - make_interval(days => ?)", Integer.class, t, DocumentCleanupRules.ROLLBACK_DAYS);
        int released = count("SELECT count(*) FROM audit_document_migration_items WHERE tenant_id = ? AND legacy_released_at IS NOT NULL", t);
        return new Readiness(blockers.isEmpty(), blockers, views, cut + released, eligible, cut - eligible, released, DocumentCleanupRules.ROLLBACK_DAYS,
                "Releasing blanks the database copy of a file, so rollback to the database is no longer possible for it; the copy in Documents is then the only one. A released file can be restored from Documents.");
    }

    private int count(String sql, UUID t) { return jdbc.queryForObject(sql, Integer.class, t); }

    /** Reads up to {@code sample} cut-over files straight from Documents and compares each with the source checksum. Passing records the retrieval confirmation. */
    public TestResult retrievalTest(TenantId tenant, int sample, UUID by) {
        UUID t = tenant.getValue();
        int n = Math.max(1, Math.min(sample, 50));
        List<Map<String, Object>> items = jdbc.queryForList("SELECT id, file_name, document_id, document_version_no, source_sha256 FROM audit_document_migration_items WHERE tenant_id = ? AND status = 'CUTOVER' ORDER BY random() LIMIT ?", t, n);
        List<String> problems = new ArrayList<>();
        for (Map<String, Object> it : items) {
            try {
                byte[] bytes = documents.download(tenant, (UUID) it.get("document_id"), (Integer) it.get("document_version_no"), by).content();
                String sha = EvidenceFingerprint.sha256Hex(bytes);
                if (!sha.equalsIgnoreCase((String) it.get("source_sha256"))) problems.add(it.get("file_name") + ": the copy does not match the source checksum.");
            } catch (RuntimeException e) {
                problems.add(it.get("file_name") + ": could not be read from Documents.");
            }
        }
        if (items.isEmpty()) problems.add("No file has been cut over, so there is nothing to test.");
        boolean pass = problems.isEmpty();
        if (pass) upsertGate(t, DocumentCleanupRules.RETRIEVAL, by, "Read " + items.size() + " cut-over file(s) back from Documents; all matched.");
        trail.record(tenant, "AUDIT_DOCUMENT_RETRIEVAL_TEST", "AUDIT_DOCUMENT_MIGRATION", t, Map.of(), Map.of("tested", items.size(), "failed", problems.size(), "passed", pass));
        return new TestResult(items.size(), pass ? 0 : problems.size(), pass, problems.size() > 20 ? problems.subList(0, 20) : problems);
    }

    /** Records the two confirmations only a person can give: that backups were checked, and the owner's approval. */
    public void confirm(TenantId tenant, String gate, String note, UUID by) {
        if (!DocumentCleanupRules.BACKUPS.equals(gate) && !DocumentCleanupRules.APPROVAL.equals(gate))
            throw new HandyFlowException("Only the backup check and the owner approval are confirmed by a person; the retrieval test is run.", HttpStatus.BAD_REQUEST, "AUDIT_DOCUMENT_CLEANUP_INVALID");
        if (note == null || note.isBlank())
            throw new HandyFlowException("Say what was checked or approved (for example which backup, and when it was restored in a test).", HttpStatus.BAD_REQUEST, "AUDIT_DOCUMENT_CLEANUP_INVALID");
        upsertGate(tenant.getValue(), gate, by, note.trim());
        trail.record(tenant, "AUDIT_DOCUMENT_CLEANUP_CONFIRMED", "AUDIT_DOCUMENT_MIGRATION", tenant.getValue(), Map.of(), Map.of("gate", gate, "note", note.trim()));
    }

    private void upsertGate(UUID t, String gate, UUID by, String note) {
        jdbc.update("INSERT INTO audit_document_cleanup_gates (tenant_id, gate, confirmed_by, confirmed_at, note) VALUES (?, ?, ?, now(), ?) ON CONFLICT (tenant_id, gate) DO UPDATE SET confirmed_by = EXCLUDED.confirmed_by, confirmed_at = now(), note = EXCLUDED.note",
                t, gate, by, note);
    }

    /** Blanks the database copy of up to {@code limit} eligible files. Refuses unless every condition is met. Each file is read back from Documents first. */
    public ReleaseResult release(TenantId tenant, int limit, UUID by) {
        UUID t = tenant.getValue();
        Readiness r = readiness(tenant, by);
        if (!r.ready()) throw new HandyFlowException("Not ready to release: " + String.join(" ", r.blockers()), HttpStatus.CONFLICT, "AUDIT_DOCUMENT_CLEANUP_NOT_READY");
        int lim = Math.max(1, Math.min(limit, 100));
        List<Map<String, Object>> items = jdbc.queryForList("SELECT id, source_file_id, document_id, document_version_no, source_sha256 FROM audit_document_migration_items WHERE tenant_id = ? AND status = 'CUTOVER' AND legacy_released_at IS NULL AND cutover_at <= now() - make_interval(days => ?) ORDER BY cutover_at LIMIT ?",
                t, DocumentCleanupRules.ROLLBACK_DAYS, lim);
        int done = 0, held = 0;
        for (Map<String, Object> it : items) {
            UUID id = (UUID) it.get("id");
            String problem = recheck(tenant, it, by);
            if (problem != null) {
                jdbc.update("UPDATE audit_document_migration_items SET reason = ?, updated_at = now() WHERE tenant_id = ? AND id = ?", "Not released: " + problem, t, id);
                held++;
                continue;
            }
            Boolean ok = tx.execute(s -> {
                int a = jdbc.update("UPDATE audit_workpaper_files SET file_content_base64 = '' WHERE tenant_id = ? AND id = ?", t, it.get("source_file_id"));
                int b = jdbc.update("UPDATE audit_document_migration_items SET legacy_released_at = now(), legacy_released_by = ?, reason = NULL, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'CUTOVER' AND legacy_released_at IS NULL", by, t, id);
                if (a != 1 || b != 1) { s.setRollbackOnly(); return false; }
                return true;
            });
            if (Boolean.TRUE.equals(ok)) done++; else held++;
        }
        if (!items.isEmpty()) trail.record(tenant, "AUDIT_DOCUMENT_LEGACY_RELEASED", "AUDIT_DOCUMENT_MIGRATION", t, Map.of(), Map.of("released", done, "held", held));
        return new ReleaseResult(done, held);
    }

    private String recheck(TenantId tenant, Map<String, Object> it, UUID by) {
        try {
            byte[] bytes = documents.download(tenant, (UUID) it.get("document_id"), (Integer) it.get("document_version_no"), by).content();
            return EvidenceFingerprint.sha256Hex(bytes).equalsIgnoreCase((String) it.get("source_sha256")) ? null : "the copy in Documents no longer matches the source checksum.";
        } catch (RuntimeException e) {
            log.warn("Release re-check failed for item {}: {}", it.get("id"), e.toString());
            return "the copy could not be read from Documents.";
        }
    }

    /** Puts the bytes of a released file back into the database from Documents (after checking them), so it can be rolled back or inspected again. */
    public void restore(TenantId tenant, UUID id, UUID by) {
        UUID t = tenant.getValue();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT source_file_id, document_id, document_version_no, source_sha256, legacy_released_at FROM audit_document_migration_items WHERE tenant_id = ? AND id = ?", t, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Migration item", id.toString());
        Map<String, Object> it = rows.get(0);
        if (it.get("legacy_released_at") == null) throw new HandyFlowException("This file's database copy has not been released.", HttpStatus.BAD_REQUEST, "AUDIT_DOCUMENT_CLEANUP_INVALID");
        byte[] bytes;
        try { bytes = documents.download(tenant, (UUID) it.get("document_id"), (Integer) it.get("document_version_no"), by).content(); }
        catch (RuntimeException e) { throw new HandyFlowException("The copy could not be read from Documents, so nothing was restored.", HttpStatus.BAD_GATEWAY, "AUDIT_DOCUMENT_UNAVAILABLE"); }
        if (!EvidenceFingerprint.sha256Hex(bytes).equalsIgnoreCase((String) it.get("source_sha256")))
            throw new HandyFlowException("The copy in Documents does not match the source checksum, so nothing was restored.", HttpStatus.CONFLICT, "AUDIT_DOCUMENT_CLEANUP_INVALID");
        String b64 = Base64.getEncoder().encodeToString(bytes);
        tx.executeWithoutResult(s -> {
            jdbc.update("UPDATE audit_workpaper_files SET file_content_base64 = ? WHERE tenant_id = ? AND id = ?", b64, t, it.get("source_file_id"));
            jdbc.update("UPDATE audit_document_migration_items SET legacy_released_at = NULL, legacy_released_by = NULL, updated_at = now() WHERE tenant_id = ? AND id = ?", t, id);
        });
        trail.record(tenant, "AUDIT_DOCUMENT_LEGACY_RESTORED", "AUDIT_DOCUMENT_MIGRATION_ITEM", id, Map.of(), Map.of("restoredFrom", "documents"));
    }
}
