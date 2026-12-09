package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.UploadHead;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Files a client sends from the portal in answer to a request, and the practice's access to them. The client is the one the portal login is granted; the
 * request id must belong to that client, and another client's request looks like one that does not exist. The bytes go to the shared file storage.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BkRequestFileService {

    private final JdbcTemplate jdbc;
    private final BkPortalDataService portalData;
    private final BkClientAccessService access;
    private final FileStorageService storage;
    private final AuditTrailFacade trail;

    public record FileInfo(UUID id, UUID queryId, String fileName, String contentType, long sizeBytes, Instant uploadedAt) {}
    public record Download(String fileName, String contentType, byte[] bytes) {}

    @Transactional
    public List<FileInfo> upload(TenantId tenant, UUID portalUserId, UUID queryId, MultipartFile file) {
        UUID clientId = portalData.resolveClientId(tenant, portalUserId);
        if (file == null) throw new HandyFlowException("Choose a file to send.", HttpStatus.BAD_REQUEST, "FILE_MISSING");
        List<String> status = jdbc.queryForList("SELECT status FROM bk_client_queries WHERE id = ? AND tenant_id = ? AND client_id = ?",
                String.class, queryId, tenant.getValue(), clientId);
        if (status.isEmpty()) throw new HandyFlowException("Request not found", HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND");
        Integer already = jdbc.queryForObject("SELECT count(*) FROM bk_client_query_files WHERE tenant_id = ? AND client_id = ? AND query_id = ?",
                Integer.class, tenant.getValue(), clientId, queryId);
        String name = BkUploadRules.safeName(file.getOriginalFilename());
        String problem = BkUploadRules.problem(status.get(0), already == null ? 0 : already, name, file.getSize(), UploadHead.of(file));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "FILE_REFUSED");

        String key;
        try {
            key = storage.store("bookkeeping/" + tenant.getValue() + "/" + clientId + "/requests/" + queryId, name, file.getContentType(), file.getBytes());
        } catch (IOException e) {
            throw new HandyFlowException("The file could not be saved. Please try again.", HttpStatus.INTERNAL_SERVER_ERROR, "FILE_STORE_FAILED");
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO bk_client_query_files (id, tenant_id, client_id, query_id, storage_key, file_name, content_type, size_bytes, uploaded_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", id, tenant.getValue(), clientId, queryId, key, name, file.getContentType(), file.getSize(), portalUserId);
        } catch (RuntimeException e) {
            try { storage.delete(key); } catch (IOException ignored) { log.warn("[Bookkeeping] could not remove an unrecorded upload {}", key); }
            throw e;
        }
        trail.record(tenant, "BK_CLIENT_REQUEST_FILE_ADDED", "BK_CLIENT_QUERY", queryId, Map.of(),
                Map.of("fileId", id.toString(), "fileName", name, "sizeBytes", String.valueOf(file.getSize()), "uploadedBy", String.valueOf(portalUserId), "viaPortal", true));
        return filesFor(tenant, clientId, queryId);
    }

    /** The client takes back a file they sent, while the request is still open. The row goes first; a storage failure afterwards leaves only an unreferenced blob, which is logged. */
    @Transactional
    public List<FileInfo> remove(TenantId tenant, UUID portalUserId, UUID queryId, UUID fileId) {
        UUID clientId = portalData.resolveClientId(tenant, portalUserId);
        List<String> status = jdbc.queryForList("SELECT status FROM bk_client_queries WHERE id = ? AND tenant_id = ? AND client_id = ?",
                String.class, queryId, tenant.getValue(), clientId);
        if (status.isEmpty()) throw new HandyFlowException("Request not found", HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND");
        String problem = BkUploadRules.removeProblem(status.get(0));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "FILE_LOCKED");
        List<String[]> rows = jdbc.query("SELECT storage_key, file_name FROM bk_client_query_files WHERE id = ? AND tenant_id = ? AND client_id = ? AND query_id = ?",
                (rs, n) -> new String[]{rs.getString(1), rs.getString(2)}, fileId, tenant.getValue(), clientId, queryId);
        if (rows.isEmpty()) throw new HandyFlowException("File not found", HttpStatus.NOT_FOUND, "FILE_NOT_FOUND");
        jdbc.update("DELETE FROM bk_client_query_files WHERE id = ? AND tenant_id = ? AND client_id = ? AND query_id = ?", fileId, tenant.getValue(), clientId, queryId);
        try { storage.delete(rows.get(0)[0]); } catch (IOException | RuntimeException e) { log.warn("[Bookkeeping] removed file row {} but could not delete its stored bytes {}", fileId, rows.get(0)[0]); }
        trail.record(tenant, "BK_CLIENT_REQUEST_FILE_REMOVED", "BK_CLIENT_QUERY", queryId, Map.of("fileId", fileId.toString(), "fileName", rows.get(0)[1]),
                Map.of("removedBy", String.valueOf(portalUserId), "viaPortal", true));
        return filesFor(tenant, clientId, queryId);
    }

    @Transactional(readOnly = true)
    public List<FileInfo> listMine(TenantId tenant, UUID portalUserId, UUID queryId) {
        return filesFor(tenant, portalData.resolveClientId(tenant, portalUserId), queryId);
    }

    @Transactional(readOnly = true)
    public List<FileInfo> list(TenantId tenant, UUID clientId, UUID queryId) {
        access.require(tenant, clientId);
        return filesFor(tenant, clientId, queryId);
    }

    @Transactional(readOnly = true)
    public Download download(TenantId tenant, UUID clientId, UUID fileId) {
        access.require(tenant, clientId);
        List<Object[]> rows = jdbc.query("SELECT storage_key, file_name, content_type FROM bk_client_query_files WHERE id = ? AND tenant_id = ? AND client_id = ?",
                (rs, n) -> new Object[]{rs.getString(1), rs.getString(2), rs.getString(3)}, fileId, tenant.getValue(), clientId);
        if (rows.isEmpty()) throw new HandyFlowException("File not found", HttpStatus.NOT_FOUND, "FILE_NOT_FOUND");
        try {
            return new Download((String) rows.get(0)[1], (String) rows.get(0)[2], storage.retrieve((String) rows.get(0)[0]));
        } catch (IOException e) {
            throw new HandyFlowException("The file could not be read. Please try again.", HttpStatus.INTERNAL_SERVER_ERROR, "FILE_READ_FAILED");
        }
    }

    private List<FileInfo> filesFor(TenantId tenant, UUID clientId, UUID queryId) {
        return jdbc.query("""
                SELECT id, query_id, file_name, content_type, size_bytes, uploaded_at FROM bk_client_query_files
                 WHERE tenant_id = ? AND client_id = ? AND query_id = ? ORDER BY uploaded_at""",
                (rs, n) -> new FileInfo(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getTimestamp(6).toInstant()),
                tenant.getValue(), clientId, queryId);
    }
}
