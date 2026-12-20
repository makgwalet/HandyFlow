package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerGlService;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerGlService.GlSettings;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerGlService.PostRow;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerGlService.SaveRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Owner statements and the general ledger (PR-20): which accounts to use, and what happened to each statement's journals. */
@RestController
@RequestMapping("/api/v1/property/owner-gl")
@RequiredArgsConstructor
@Tag(name = "Property owner statements to GL")
public class PropertyOwnerGlController {

    private final PropertyOwnerGlService service;
    private final FeatureGuard featureGuard;

    public record RetryRequest(String event, UUID bankAccountId) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<GlSettings>> settings() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAnyAuthority('PROPERTY_SETUP','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<GlSettings>> save(@RequestBody SaveRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.save(TenantContext.getTenantIdAsObject(), req, user())));
    }

    @GetMapping("/statements/{id}/posts")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<PostRow>>> posts(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.posts(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/statements/{id}/retry")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<List<PostRow>>> retry(@PathVariable UUID id, @RequestBody RetryRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.retry(TenantContext.getTenantIdAsObject(), id, req.event(), req.bankAccountId())));
    }
}
