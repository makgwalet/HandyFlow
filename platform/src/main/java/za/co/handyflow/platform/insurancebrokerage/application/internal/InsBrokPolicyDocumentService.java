package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokDocumentRules;
import za.co.handyflow.platform.shared.FileSignatureRules;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Files kept against a policy. Everything here is limited to policies of clients the caller may see. A file is private until staff share it with the client;
 * sharing and un-sharing are recorded in the client's history by document type only (never the file name, which staff chose and may hold personal detail).
 */
@Service
@RequiredArgsConstructor
public class InsBrokPolicyDocumentService {

    public record Doc(UUID id, String docType, String fileName, String contentType, long sizeBytes, boolean sharedWithClient, Instant sharedAt, String uploadedName, Instant uploadedAt) {}
    public record Download(String fileName, String contentType, byte[] bytes) {}

    private static final String COLS = "id, doc_type, file_name, content_type, size_bytes, shared_with_client, shared_at, uploaded_name, uploaded_at";

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;
    private final FileStorageService storage;

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "INSURANCEBROKERAGE_DOCUMENT_INVALID"); }

    private static Doc map(java.sql.ResultSet rs) throws java.sql.SQLException {
        OffsetDateTime shared = rs.getObject("shared_at", OffsetDateTime.class);
        return new Doc(rs.getObject("id", UUID.class), rs.getString("doc_type"), rs.getString("file_name"), rs.getString("content_type"), rs.getLong("size_bytes"),
                rs.getBoolean("shared_with_client"), shared == null ? null : shared.toInstant(), rs.getString("uploaded_name"), rs.getObject("uploaded_at", OffsetDateTime.class).toInstant());
    }

    /** The policy's client, after checking the caller may see that client. */
    private UUID clientOf(TenantId t, UUID policyId) {
        List<UUID> c = jdbc.queryForList("SELECT client_id FROM insbrok_policies WHERE tenant_id = ? AND id = ?", UUID.class, t.getValue(), policyId);
        if (c.isEmpty()) throw new ResourceNotFoundException("InsBrokPolicy", String.valueOf(policyId));
        access.requireClient(t, c.get(0));
        return c.get(0);
    }

    @Transactional(readOnly = true)
    public List<Doc> list(TenantId t, UUID policyId) {
        clientOf(t, policyId);
        return jdbc.query("SELECT " + COLS + " FROM insbrok_policy_documents WHERE tenant_id = ? AND policy_id = ? ORDER BY uploaded_at DESC LIMIT 200", (rs, n) -> map(rs), t.getValue(), policyId);
    }

    @Transactional
    public Doc upload(TenantId t, UUID policyId, String docType, MultipartFile file) {
        UUID clientId = clientOf(t, policyId);
        if (file == null || file.isEmpty()) throw bad("Choose a file to upload");
        String name = InsBrokDocumentRules.safeName(file.getOriginalFilename());
        String problem = InsBrokDocumentRules.problem(docType, name, file.getSize());
        if (problem != null) throw bad(problem);
        byte[] bytes;
        try { bytes = file.getBytes(); } catch (IOException e) { throw bad("The file could not be read"); }
        String sig = FileSignatureRules.problem(name, Arrays.copyOf(bytes, Math.min(bytes.length, FileSignatureRules.HEAD_BYTES)), FileSignatureRules.DOCUMENT_TYPES);
        if (sig != null) throw bad(sig);
        String key;
        try { key = storage.store("insurancebrokerage/" + t.getValue() + "/" + policyId, name, file.getContentType(), bytes); }
        catch (IOException e) { throw new HandyFlowException("The file could not be stored. Please try again.", HttpStatus.INTERNAL_SERVER_ERROR, "INSURANCEBROKERAGE_STORE_FAILED"); }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_policy_documents (id, tenant_id, policy_id, doc_type, file_name, content_type, size_bytes, storage_key, uploaded_by, uploaded_name) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), policyId, docType, name, file.getContentType(), bytes.length, key, InsBrokAccessService.currentUser(), currentName());
        history.record(t, "CLIENT", clientId, "DOCUMENT_ADDED", "Policy document added: " + docType);
        return one(t, id);
    }

    @Transactional(readOnly = true)
    public Download download(TenantId t, UUID policyId, UUID docId) {
        clientOf(t, policyId);
        record Row(String name, String type, String key) {}
        Row r = jdbc.query("SELECT file_name, content_type, storage_key FROM insbrok_policy_documents WHERE tenant_id = ? AND policy_id = ? AND id = ?",
                rs -> rs.next() ? new Row(rs.getString(1), rs.getString(2), rs.getString(3)) : null, t.getValue(), policyId, docId);
        if (r == null) throw new ResourceNotFoundException("InsBrokPolicyDocument", docId.toString());
        return read(r.name(), r.type(), r.key());
    }

    /** Shares a file with the client, or takes it back. Takes effect on the next call from the client's link. */
    @Transactional
    public Doc setShared(TenantId t, UUID policyId, UUID docId, boolean shared) {
        UUID clientId = clientOf(t, policyId);
        Doc d = jdbc.query("SELECT " + COLS + " FROM insbrok_policy_documents WHERE tenant_id = ? AND policy_id = ? AND id = ?", rs -> rs.next() ? map(rs) : null, t.getValue(), policyId, docId);
        if (d == null) throw new ResourceNotFoundException("InsBrokPolicyDocument", docId.toString());
        if (d.sharedWithClient() != shared) {
            jdbc.update("UPDATE insbrok_policy_documents SET shared_with_client = ?, shared_at = CASE WHEN ? THEN now() ELSE NULL END WHERE tenant_id = ? AND id = ?", shared, shared, t.getValue(), docId);
            history.record(t, "CLIENT", clientId, shared ? "DOCUMENT_SHARED" : "DOCUMENT_UNSHARED", (shared ? "Policy document shared with the client: " : "Policy document no longer shared with the client: ") + d.docType());
        }
        return one(t, docId);
    }

    @Transactional
    public void delete(TenantId t, UUID policyId, UUID docId) {
        UUID clientId = clientOf(t, policyId);
        record Row(String type, String key) {}
        Row r = jdbc.query("SELECT doc_type, storage_key FROM insbrok_policy_documents WHERE tenant_id = ? AND policy_id = ? AND id = ?",
                rs -> rs.next() ? new Row(rs.getString(1), rs.getString(2)) : null, t.getValue(), policyId, docId);
        if (r == null) throw new ResourceNotFoundException("InsBrokPolicyDocument", docId.toString());
        jdbc.update("DELETE FROM insbrok_policy_documents WHERE tenant_id = ? AND policy_id = ? AND id = ?", t.getValue(), policyId, docId);
        try { storage.delete(r.key()); } catch (IOException ignored) { /* the row is gone, so the file can no longer be reached; a stray file is harmless */ }
        history.record(t, "CLIENT", clientId, "DOCUMENT_REMOVED", "Policy document removed: " + r.type());
    }

    /** For the client's link: a file only if it is shared, belongs to a policy of that client, and is in that company. No sign-in, so no access check here. */
    @Transactional(readOnly = true)
    public Download downloadShared(UUID tenantId, UUID clientId, UUID docId) {
        record Row(String name, String type, String key) {}
        Row r = jdbc.query("SELECT d.file_name, d.content_type, d.storage_key FROM insbrok_policy_documents d JOIN insbrok_policies p ON p.id = d.policy_id AND p.tenant_id = d.tenant_id "
                        + "WHERE d.tenant_id = ? AND p.client_id = ? AND d.id = ? AND d.shared_with_client = true AND p.status <> 'QUOTE'",
                rs -> rs.next() ? new Row(rs.getString(1), rs.getString(2), rs.getString(3)) : null, tenantId, clientId, docId);
        if (r == null) throw new HandyFlowException("This link is not available", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return read(r.name(), r.type(), r.key());
    }

    private Download read(String name, String type, String key) {
        try { return new Download(name, type, storage.retrieve(key)); }
        catch (IOException e) { throw new HandyFlowException("The file could not be read from storage", HttpStatus.INTERNAL_SERVER_ERROR, "INSURANCEBROKERAGE_READ_FAILED"); }
    }

    private Doc one(TenantId t, UUID id) {
        return jdbc.query("SELECT " + COLS + " FROM insbrok_policy_documents WHERE tenant_id = ? AND id = ?", rs -> rs.next() ? map(rs) : null, t.getValue(), id);
    }

    private static String currentName() {
        try { return TenantContext.getCurrentUserName(); } catch (RuntimeException e) { return null; }
    }
}
