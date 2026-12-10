package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Files kept against an evidence item. Each upload is a new version with its SHA-256 hash; nothing is overwritten or deleted.
 * A download re-checks the hash, so a file that no longer matches is refused. Every query is limited to the firm and the engagement.
 */
@Slf4j
@Service("auditPracticeEvidenceFileService")
@RequiredArgsConstructor
public class EvidenceFileService {

    public record FileInfo(UUID id, UUID evidenceId, int version, String fileName, String contentType, long sizeBytes, String sha256, UUID uploadedBy, String uploadedByName, OffsetDateTime uploadedAt) {}
    public record Download(String fileName, String contentType, byte[] content, UUID id) {}

    private final JdbcTemplate jdbc;
    private final FileStorageService storage;

    @Transactional
    public FileInfo upload(TenantId t, UUID engagementId, UUID evidenceId, MultipartFile file, UUID by) {
        List<String> st = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (st.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        String closed = PbcRules.openProblem(st.get(0));
        if (closed != null) throw new HandyFlowException(closed, HttpStatus.CONFLICT, "ENGAGEMENT_CLOSED");
        Integer found = jdbc.queryForObject("SELECT count(*) FROM ap_evidence WHERE tenant_id = ? AND engagement_id = ? AND id = ?", Integer.class, t.getValue(), engagementId, evidenceId);
        if (found == null || found == 0) throw new ResourceNotFoundException("Evidence", evidenceId.toString());
        if (file == null || file.isEmpty()) throw new HandyFlowException("Choose a file to upload.", HttpStatus.BAD_REQUEST, "INVALID_FILE");
        String name = EvidenceFileRules.safeFileName(file.getOriginalFilename());
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new HandyFlowException("The file could not be read.", HttpStatus.BAD_REQUEST, "FILE_UNREADABLE");
        }
        String problem = EvidenceFileRules.fileProblem(name, bytes.length, Arrays.copyOf(bytes, Math.min(bytes.length, 1024)));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_FILE");
        String sha = EvidenceFileRules.sha256(bytes);
        String type = file.getContentType() == null || file.getContentType().isBlank() ? null : file.getContentType().trim();
        if (type != null && type.length() > 150) type = type.substring(0, 150);
        String key;
        try {
            key = storage.store("auditpractice-evidence/" + t.getValue() + "/" + engagementId, name, type, bytes);
        } catch (IOException e) {
            log.error("Could not store evidence file for {}: {}", evidenceId, e.getMessage());
            throw new HandyFlowException("The file could not be saved. Try again.", HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED");
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO ap_evidence_files (id, tenant_id, engagement_id, evidence_id, version, file_name, content_type, size_bytes, sha256, storage_key, uploaded_by) "
                            + "SELECT ?, ?, ?, ?, COALESCE(MAX(version), 0) + 1, ?, ?, ?, ?, ?, ? FROM ap_evidence_files WHERE tenant_id = ? AND evidence_id = ?",
                    id, t.getValue(), engagementId, evidenceId, name, type, (long) bytes.length, sha, key, by, t.getValue(), evidenceId);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("Someone else attached a file at the same moment. Please try again.", HttpStatus.CONFLICT, "CONFLICT");
        }
        for (FileInfo f : list(t, engagementId)) if (f.id().equals(id)) return f;
        throw new ResourceNotFoundException("EvidenceFile", id.toString());
    }

    /** Every stored version for the engagement, newest first within each evidence item. */
    @Transactional(readOnly = true)
    public List<FileInfo> list(TenantId t, UUID engagementId) {
        return jdbc.query("SELECT f.id, f.evidence_id, f.version, f.file_name, f.content_type, f.size_bytes, f.sha256, f.uploaded_by, "
                        + "trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), f.uploaded_at "
                        + "FROM ap_evidence_files f LEFT JOIN users u ON u.id = f.uploaded_by WHERE f.tenant_id = ? AND f.engagement_id = ? ORDER BY f.evidence_id, f.version DESC",
                (rs, i) -> new FileInfo(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getLong(6), rs.getString(7),
                        rs.getObject(8, UUID.class), rs.getString(9), rs.getObject(10, OffsetDateTime.class)), t.getValue(), engagementId);
    }

    /** Returns the file only if it still matches the hash recorded when it was stored. */
    @Transactional(readOnly = true)
    public Download download(TenantId t, UUID engagementId, UUID fileId) {
        List<String[]> rows = jdbc.query("SELECT file_name, content_type, storage_key, sha256 FROM ap_evidence_files WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)}, t.getValue(), engagementId, fileId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("EvidenceFile", fileId.toString());
        String[] r = rows.get(0);
        byte[] bytes;
        try {
            bytes = storage.retrieve(r[2]);
        } catch (IOException e) {
            throw new HandyFlowException("The file could not be read.", HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED");
        }
        if (!EvidenceFileRules.intact(bytes, r[3])) {
            log.error("Evidence file {} no longer matches its recorded hash", fileId);
            throw new HandyFlowException("This file no longer matches the fingerprint recorded when it was stored, so it was not released. Tell your administrator.", HttpStatus.CONFLICT, "INTEGRITY_FAILED");
        }
        return new Download(r[0], r[1], bytes, fileId);
    }
}
