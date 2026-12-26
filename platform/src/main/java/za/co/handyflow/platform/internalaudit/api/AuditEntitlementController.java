package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditEntitlementService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditEntitlementService.View;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Tier and limits", description = "The business's Internal Audit tier, what it allows and where usage stands. Assigning a tier uses the existing module tier endpoints.")
public class AuditEntitlementController {
    private final AuditEntitlementService service;
    private final FeatureGuard featureGuard;

    public record ModeBody(String enforcement) {}

    @GetMapping("/api/v1/internal-audit/entitlements")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Tier, limits and usage, with a warning at 80 and 100 percent. No tier means no limits.")
    public ResponseEntity<ApiResponse<View>> mine() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/api/v1/admin/internal-audit/tenants/{tenantId}/entitlement")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    @Operation(summary = "A business's Internal Audit tier, limits and usage (platform administrator)")
    public ResponseEntity<ApiResponse<View>> forTenant(@PathVariable UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantId.of(tenantId))));
    }

    @PutMapping("/api/v1/admin/internal-audit/tenants/{tenantId}/entitlement")
    @PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
    @Operation(summary = "Set whether the tier is only shown (OFF), watched (MONITOR) or enforced (ENFORCE). The tier itself is assigned with the module tier endpoints.")
    public ResponseEntity<ApiResponse<View>> setMode(@PathVariable UUID tenantId, @RequestBody ModeBody b) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        UUID actor = auth == null ? null : UUID.fromString(auth.getPrincipal().toString());
        return ResponseEntity.ok(ApiResponse.success("Saved", service.setEnforcement(TenantId.of(tenantId), b.enforcement(), actor)));
    }
}
