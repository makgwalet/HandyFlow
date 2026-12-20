package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyRecoveryService;
import za.co.handyflow.platform.property.application.internal.PropertyRecoveryService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Building cost pool and year-end recovery reconciliation (PR-29). Sits under /properties/{id} so the property scope check applies. */
@RestController
@RequestMapping("/api/v1/property/properties/{propertyId}/recoveries/{year}")
@RequiredArgsConstructor
@Tag(name = "Property cost recoveries")
public class PropertyRecoveryController {

    private final PropertyRecoveryService service;
    private final FeatureGuard featureGuard;

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping("/pool")
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<Pool>> pool(@PathVariable UUID propertyId, @PathVariable int year) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.pool(TenantContext.getTenantIdAsObject(), propertyId, year)));
    }

    @PutMapping("/pool")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Pool>> save(@PathVariable UUID propertyId, @PathVariable int year, @RequestBody PoolItemRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.savePoolItem(TenantContext.getTenantIdAsObject(), propertyId, year, r, user())));
    }

    @DeleteMapping("/pool/{id}")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Pool>> delete(@PathVariable UUID propertyId, @PathVariable int year, @PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.deletePoolItem(TenantContext.getTenantIdAsObject(), propertyId, year, id)));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Run>> get(@PathVariable UUID propertyId, @PathVariable int year) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject(), propertyId, year)));
    }

    @PostMapping("/calculate")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Run>> calculate(@PathVariable UUID propertyId, @PathVariable int year, @RequestBody RunRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.calculate(TenantContext.getTenantIdAsObject(), propertyId, year, r, user())));
    }

    @PostMapping("/post")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Run>> post(@PathVariable UUID propertyId, @PathVariable int year) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.post(TenantContext.getTenantIdAsObject(), propertyId, year, user())));
    }
}
