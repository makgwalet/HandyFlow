package za.co.handyflow.platform.internalaudit.api;

import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditEvidenceService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditWorkpaperAccessLog;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/workpaper-files/{fileId}")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Evidence integrity", description = "Fingerprint check and access history for workpaper files")
public class AuditEvidenceController {
    private final AuditEvidenceService service;
    private final FeatureGuard featureGuard;
    private final EngagementAccess access;

    @GetMapping("/integrity")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Check a workpaper file against the fingerprint recorded at upload (the check is logged)")
    public ResponseEntity<ApiResponse<AuditEvidenceService.Integrity>> integrity(@PathVariable UUID fileId) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.WORKPAPER, fileId);
        return ResponseEntity.ok(ApiResponse.success(service.check(TenantContext.getTenantIdAsObject(), fileId, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/access-log")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_EVIDENCE_READ_LOG')")
    @Operation(summary = "Who downloaded or checked a workpaper file, newest first (last 200)")
    public ResponseEntity<ApiResponse<List<AuditWorkpaperAccessLog.Entry>>> accessLog(@PathVariable UUID fileId) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.WORKPAPER, fileId);
        return ResponseEntity.ok(ApiResponse.success(service.accessHistory(TenantContext.getTenantIdAsObject(), fileId)));
    }
}
