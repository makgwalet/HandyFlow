package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.domain.model.AuditWorkpaperFile;
import za.co.handyflow.platform.internalaudit.domain.repository.AuditWorkpaperFileRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Integrity check and access history for workpaper files. */
@Service
@RequiredArgsConstructor
public class AuditEvidenceService {
    public record Integrity(UUID fileId, String fileName, int version, String status, String recordedSha256, String currentSha256, Instant checkedAt) {}

    private final AuditWorkpaperFileRepository files;
    private final AuditWorkpaperAccessLog accessLog;
    private final AuditTrailFacade trail;
    private final WorkpaperContentSource contentSource;

    /** Works out the file's fingerprint now and compares it with the one recorded at upload. The check itself is logged. */
    @Transactional(noRollbackFor = HandyFlowException.class)
    public Integrity check(TenantId tenant, UUID fileId, UUID userId) {
        AuditWorkpaperFile f = find(tenant, fileId);
        String current;
        try { current = EvidenceFingerprint.sha256Hex(contentSource.read(tenant, f.getId(), userId, f.getFileContentBase64())); } catch (HandyFlowException e) {
            // The document store could not return the file: that is not an integrity failure. The unavailability is already logged; tell the person plainly.
            if ("DOCUMENT_UNAVAILABLE".equals(e.getErrorCode())) throw e;
            current = null;
        } catch (RuntimeException e) { current = null; }
        EvidenceFingerprint.Result r = current == null ? EvidenceFingerprint.Result.MISMATCH
                : EvidenceFingerprint.compare(f.getContentSha256(), current);
        if (f.getContentSha256() == null || f.getContentSha256().isBlank()) r = EvidenceFingerprint.Result.NOT_RECORDED;
        accessLog.record(tenant.getValue(), f.getId(), userId, r == EvidenceFingerprint.Result.MISMATCH ? "INTEGRITY_FAILED" : "INTEGRITY_CHECK", current);
        if (r == EvidenceFingerprint.Result.MISMATCH)
            trail.record(tenant, "AUDIT_WORKPAPER_INTEGRITY_FAILED", "WORKPAPER", f.getId(), Map.of("recorded", String.valueOf(f.getContentSha256())), Map.of("found", String.valueOf(current)));
        return new Integrity(f.getId(), f.getFileName(), f.getVersionNumber(), r.name(), f.getContentSha256(), current, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<AuditWorkpaperAccessLog.Entry> accessHistory(TenantId tenant, UUID fileId) {
        find(tenant, fileId);
        return accessLog.forFile(tenant.getValue(), fileId, 200);
    }

    private AuditWorkpaperFile find(TenantId tenant, UUID fileId) {
        return files.findByTenantAndId(tenant.getValue(), fileId)
                .orElseThrow(() -> new HandyFlowException("Workpaper not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }
}
