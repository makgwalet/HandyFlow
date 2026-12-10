package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.auditpractice.application.internal.AccessLogService;
import za.co.handyflow.platform.auditpractice.application.internal.EvidenceFileService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Files kept against evidence. A download is written to the access log before the file is released. */
@RestController("auditPracticeEvidenceFileController")
@RequestMapping("/api/v1/audit-practice/engagements/{id}/evidence-files")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Evidence files")
public class EvidenceFileController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final EvidenceFileService service;
    private final AccessLogService accessLog;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<EvidenceFileService.FileInfo>>> list(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.list(tenant(), id)));
    }

    @PostMapping(consumes = "multipart/form-data") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<EvidenceFileService.FileInfo>> upload(@PathVariable UUID id, @RequestParam UUID evidenceId, @RequestParam("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("File stored", service.upload(tenant(), id, evidenceId, file, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/{fid}/download") @PreAuthorize(READ)
    public ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID fid) {
        TenantId t = tenant();
        EvidenceFileService.Download d = service.download(t, id, fid);
        accessLog.recordEvidenceFileOpen(t, TenantContext.getCurrentUserId(), id, fid);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(d.contentType() != null ? d.contentType() : "application/octet-stream"))
                .body(d.content());
    }
}
