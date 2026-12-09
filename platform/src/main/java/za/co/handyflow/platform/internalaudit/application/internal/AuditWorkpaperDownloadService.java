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

import java.util.Map;
import java.util.UUID;

/** Gives back the file that was uploaded as a workpaper, and records who took it. */
@Service
@RequiredArgsConstructor
public class AuditWorkpaperDownloadService {
    public record Download(String fileName, String mimeType, byte[] content) {}

    private final AuditWorkpaperFileRepository files;
    private final AuditTrailFacade trail;
    private final AuditWorkpaperAccessLog accessLog;
    private final WorkpaperContentSource contentSource;

    /** noRollbackFor: a failed integrity check must still leave its log row and trail entry behind. */
    @Transactional(noRollbackFor = HandyFlowException.class)
    public Download download(TenantId tenant, UUID fileId, UUID userId) {
        AuditWorkpaperFile f = files.findByTenantAndId(tenant.getValue(), fileId)
                .filter(x -> x.getDeletedAt() == null)
                .orElseThrow(() -> new HandyFlowException("Workpaper not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        if (!contentSource.hasContent(tenant, f.getId(), f.getFileContentBase64()))
            throw new HandyFlowException("This workpaper has no stored file", HttpStatus.NOT_FOUND, "NO_CONTENT");
        byte[] bytes;
        try { bytes = contentSource.read(tenant, f.getId(), userId, f.getFileContentBase64()); }
        catch (IllegalArgumentException e) { throw new HandyFlowException("The stored file is damaged", HttpStatus.INTERNAL_SERVER_ERROR, "CORRUPT_FILE"); }
        String current = EvidenceFingerprint.sha256Hex(bytes);
        if (EvidenceFingerprint.compare(f.getContentSha256(), current) == EvidenceFingerprint.Result.MISMATCH) {
            accessLog.record(tenant.getValue(), f.getId(), userId, "INTEGRITY_FAILED", current);
            trail.record(tenant, "AUDIT_WORKPAPER_INTEGRITY_FAILED", "WORKPAPER", f.getId(), Map.of("recorded", f.getContentSha256()), Map.of("found", current));
            throw new HandyFlowException("This file no longer matches the fingerprint recorded when it was uploaded, so it was not released. Tell the head of internal audit.",
                    HttpStatus.CONFLICT, "INTEGRITY_FAILED");
        }
        accessLog.record(tenant.getValue(), f.getId(), userId, "DOWNLOAD", current);
        trail.record(tenant, "AUDIT_WORKPAPER_DOWNLOADED", "WORKPAPER", f.getId(), null, Map.of("fileName", f.getFileName(), "version", f.getVersionNumber()));
        return new Download(DownloadNames.safe(f.getFileName()), f.getMimeType() == null ? "application/octet-stream" : f.getMimeType(), bytes);
    }
}
