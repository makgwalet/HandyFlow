package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.AccessLogService;
import za.co.handyflow.platform.auditpractice.application.internal.ExportService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** Downloads one engagement's records as a zip. It includes irregularity matters, so it needs the manage permission, and every download is written to the access log first. */
@RestController("auditPracticeExportController")
@RequestMapping("/api/v1/audit-practice/engagements/{id}/export")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Engagement file export")
public class ExportController {

    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final ExportService service;
    private final AccessLogService accessLog;
    private final FeatureGuard featureGuard;

    @GetMapping @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> download(@PathVariable UUID id) {
        featureGuard.requireModule("auditpractice");
        TenantId t = TenantContext.getTenantIdAsObject();
        UUID user = TenantContext.getCurrentUserId();
        ExportService.Result r = service.build(t, id, String.valueOf(user));
        accessLog.recordFileExport(t, user, id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(r.fileName()).build().toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(r.bytes());
    }
}
