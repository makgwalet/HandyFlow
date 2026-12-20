package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerPortalService;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerPortalService.GrantRow;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Staff invite an owner to the owner portal, and take access away (PR-21). */
@RestController
@RequestMapping("/api/v1/property/owners/{ownerId}/portal-access")
@RequiredArgsConstructor
@Tag(name = "Property owner portal access")
public class PropertyOwnerPortalAdminController {

    private final PropertyOwnerPortalService service;
    private final FeatureGuard featureGuard;

    public record InviteRequest(String email) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<GrantRow>>> list(@PathVariable UUID ownerId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.grants(TenantContext.getTenantIdAsObject(), ownerId)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<GrantRow>> invite(@PathVariable UUID ownerId, @RequestBody InviteRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Invite sent", service.invite(TenantContext.getTenantIdAsObject(), ownerId, req.email(), user())));
    }

    @PostMapping("/{grantId}/revoke")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Void>> revoke(@PathVariable UUID ownerId, @PathVariable UUID grantId) {
        featureGuard.requireModule("property");
        service.revoke(TenantContext.getTenantIdAsObject(), ownerId, grantId, user());
        return ResponseEntity.ok(ApiResponse.success("Access removed", null));
    }
}
