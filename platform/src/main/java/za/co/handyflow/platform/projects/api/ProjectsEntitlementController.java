package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.projects.application.internal.ProjectsEntitlementService;
import za.co.handyflow.platform.projects.application.internal.ProjectsEntitlementService.View;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Projects - Tier and limits", description = "The company's tier, what it allows and where usage stands. No tier or limit is shipped; a platform administrator defines them.")
public class ProjectsEntitlementController {
    private final ProjectsEntitlementService service;

    public record ModeBody(String enforcement) {}
    public record TierBody(String name, int sortOrder) {}
    public record LimitBody(Integer limitValue, BigDecimal extraUnitPrice) {}

    @GetMapping("/api/v1/projects/entitlements")
    @PreAuthorize("hasAuthority('PM_READ')")
    @Operation(summary = "Tier, limits and usage, with a warning at 80 and 100 percent. No tier means no limits.")
    public ResponseEntity<ApiResponse<View>> mine() {
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/api/v1/admin/projects/tenants/{tenantId}/entitlement")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    public ResponseEntity<ApiResponse<View>> forTenant(@PathVariable UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantId.of(tenantId))));
    }

    @PutMapping("/api/v1/admin/projects/tenants/{tenantId}/entitlement")
    @PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
    @Operation(summary = "Set whether the tier is only shown (OFF), watched (MONITOR) or enforced (ENFORCE) for active projects")
    public ResponseEntity<ApiResponse<View>> setMode(@PathVariable UUID tenantId, @RequestBody ModeBody b) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        UUID actor = auth == null ? null : UUID.fromString(auth.getPrincipal().toString());
        return ResponseEntity.ok(ApiResponse.success("Saved", service.setEnforcement(TenantId.of(tenantId), b.enforcement(), actor)));
    }

    @PutMapping("/api/v1/admin/projects/tiers/{tierCode}")
    @PreAuthorize("hasAuthority('ADMIN_PRICING_MANAGE')")
    @Operation(summary = "Define (or rename) a tier. Prices and tier assignment use the existing module tier endpoints")
    public ResponseEntity<ApiResponse<Void>> defineTier(@PathVariable String tierCode, @RequestBody TierBody b) {
        service.defineTier(tierCode, b.name(), b.sortOrder());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @PutMapping("/api/v1/admin/projects/tiers/{tierCode}/limits/{limitKey}")
    @PreAuthorize("hasAuthority('ADMIN_PRICING_MANAGE')")
    @Operation(summary = "Set a tier's limit (ACTIVE_PROJECTS or INTERNAL_USERS). An empty value means no limit")
    public ResponseEntity<ApiResponse<Void>> setLimit(@PathVariable String tierCode, @PathVariable String limitKey, @RequestBody LimitBody b) {
        service.setLimit(tierCode, limitKey, b.limitValue(), b.extraUnitPrice());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
