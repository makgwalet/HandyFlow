package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkEntitlementService;
import za.co.handyflow.platform.bookkeeping.application.internal.BkEntitlementService.View;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - Tier and limits", description = "The practice's Bookkeeping tier, what it allows and where usage stands. Assigning a tier uses the existing module tier endpoints.")
public class BkEntitlementController {
    private final BkEntitlementService service;
    private final FeatureGuard featureGuard;

    public record ModeBody(String enforcement) {}

    @GetMapping("/api/v1/bookkeeping/entitlements")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Tier, limits and usage, with a warning at 80 and 100 percent. No tier means no limits.")
    public ResponseEntity<ApiResponse<View>> mine() {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/api/v1/admin/bookkeeping/tenants/{tenantId}/entitlement")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    @Operation(summary = "A practice's Bookkeeping tier, limits and usage (platform administrator)")
    public ResponseEntity<ApiResponse<View>> forTenant(@PathVariable UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantId.of(tenantId))));
    }

    @PutMapping("/api/v1/admin/bookkeeping/tenants/{tenantId}/entitlement")
    @PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
    @Operation(summary = "Set whether the tier is only shown (OFF), watched (MONITOR) or enforced (ENFORCE) for client files. The tier itself is assigned with the module tier endpoints.")
    public ResponseEntity<ApiResponse<View>> setMode(@PathVariable UUID tenantId, @RequestBody ModeBody b) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        UUID actor = auth == null ? null : UUID.fromString(auth.getPrincipal().toString());
        return ResponseEntity.ok(ApiResponse.success("Saved", service.setEnforcement(TenantId.of(tenantId), b.enforcement(), actor)));
    }
}
