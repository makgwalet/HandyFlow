package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditSetupService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditSetupService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Setup and usage", description = "Guided setup checklist and usage meters with optional soft limits")
public class AuditSetupController {
    private final AuditSetupService service;
    private final FeatureGuard featureGuard;

    public record LimitRequest(Integer softLimit) {}

    @GetMapping("/setup")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "The setup checklist, worked out from what exists, and how far along it is")
    public ResponseEntity<ApiResponse<Setup>> setup() { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(service.setup(TenantContext.getTenantIdAsObject()))); }

    @GetMapping("/usage")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Usage meters with their optional soft limits")
    public ResponseEntity<ApiResponse<Usage>> usage() { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(service.usage(TenantContext.getTenantIdAsObject()))); }

    @PutMapping("/usage/limits/{meter}")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "Set or clear (null) a soft limit. It only changes how the meter is shown; nothing is blocked.")
    public ResponseEntity<ApiResponse<Usage>> setLimit(@PathVariable String meter, @RequestBody LimitRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.setLimit(TenantContext.getTenantIdAsObject(), meter, req.softLimit(), TenantContext.getCurrentUserId())));
    }
}
