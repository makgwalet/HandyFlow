package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyEntitlementService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyEntitlementService.View;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Tier and limits", description = "The agency's tier, what it allows and where usage stands. No tier or limit is shipped; a platform administrator defines them.")
public class CollAgencyEntitlementController {
    private final CollAgencyEntitlementService service;
    private final FeatureGuard featureGuard;

    public record ModeBody(String enforcement) {}
    public record TierBody(String name, int sortOrder) {}
    public record LimitBody(Integer limitValue, BigDecimal extraUnitPrice) {}

    @GetMapping("/api/v1/collections-agency/entitlements")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Tier, limits and usage, with a warning at 80 and 100 percent. No tier means no limits.")
    public ResponseEntity<ApiResponse<View>> mine() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/api/v1/admin/collections-agency/tenants/{tenantId}/entitlement")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    public ResponseEntity<ApiResponse<View>> forTenant(@PathVariable UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantId.of(tenantId))));
    }

    @PutMapping("/api/v1/admin/collections-agency/tenants/{tenantId}/entitlement")
    @PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
    @Operation(summary = "Set whether the tier is only shown (OFF), watched (MONITOR) or enforced (ENFORCE) for creditor clients and collectors")
    public ResponseEntity<ApiResponse<View>> setMode(@PathVariable UUID tenantId, @RequestBody ModeBody b) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        UUID actor = auth == null ? null : UUID.fromString(auth.getPrincipal().toString());
        return ResponseEntity.ok(ApiResponse.success("Saved", service.setEnforcement(TenantId.of(tenantId), b.enforcement(), actor)));
    }

    @PutMapping("/api/v1/admin/collections-agency/tiers/{tierCode}")
    @PreAuthorize("hasAuthority('ADMIN_PRICING_MANAGE')")
    @Operation(summary = "Define (or rename) a tier. Prices and tier assignment use the existing module tier endpoints")
    public ResponseEntity<ApiResponse<Void>> defineTier(@PathVariable String tierCode, @RequestBody TierBody b) {
        service.defineTier(tierCode, b.name(), b.sortOrder());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @PutMapping("/api/v1/admin/collections-agency/tiers/{tierCode}/limits/{limitKey}")
    @PreAuthorize("hasAuthority('ADMIN_PRICING_MANAGE')")
    @Operation(summary = "Set a tier's limit (CREDITOR_CLIENTS, COLLECTORS or ACTIVE_ACCOUNTS). An empty value means no limit")
    public ResponseEntity<ApiResponse<Void>> setLimit(@PathVariable String tierCode, @PathVariable String limitKey, @RequestBody LimitBody b) {
        service.setLimit(tierCode, limitKey, b.limitValue(), b.extraUnitPrice());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
