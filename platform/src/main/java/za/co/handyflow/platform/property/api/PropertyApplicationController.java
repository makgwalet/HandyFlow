package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyApplicationService;
import za.co.handyflow.platform.property.application.internal.PropertyApplicationService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Listings, applications and screening for staff (PR-28). Ids sit under /properties/... so the property scope check covers them. */
@RestController
@RequestMapping("/api/v1/property/properties/applications")
@RequiredArgsConstructor
@Tag(name = "Property applications")
public class PropertyApplicationController {

    private final PropertyApplicationService service;
    private final FeatureGuard featureGuard;

    public record StatusRequest(String status) {}
    public record DecisionRequest(String status, String note) {}
    public record LeaseLink(UUID leaseId) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }
    private static boolean isApprover() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> java.util.Set.of("PROPERTY_APPROVE", "PROPERTY_ADMIN").contains(g.getAuthority()));
    }

    @GetMapping("/listings")
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Listing>>> listings() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.listings(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/listings")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Listing>>> add(@RequestBody ListingRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.addListing(TenantContext.getTenantIdAsObject(), r, user())));
    }

    @PutMapping("/listings/{id}/status")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Listing>>> status(@PathVariable UUID id, @RequestBody StatusRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.setListingStatus(TenantContext.getTenantIdAsObject(), id, r.status())));
    }

    @GetMapping(value = "/listings/feed.csv", produces = "text/csv")
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> feed() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv"))
                .header("Content-Disposition", "attachment; filename=\"Listings.csv\"")
                .body(service.feedCsv(TenantContext.getTenantIdAsObject()).getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Application>>> list(@RequestParam(required = false) UUID listingId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.applications(TenantContext.getTenantIdAsObject(), listingId)));
    }

    @GetMapping("/providers")
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Provider>>> providers() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.providers()));
    }

    @PostMapping("/{id}/checks")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Application>>> check(@PathVariable UUID id, @RequestBody CheckRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.runCheck(TenantContext.getTenantIdAsObject(), id, r, user())));
    }

    @PostMapping("/{id}/decision")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Application>>> decide(@PathVariable UUID id, @RequestBody DecisionRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.decide(TenantContext.getTenantIdAsObject(), id, r.status(), r.note(), isApprover(), user())));
    }

    @PostMapping("/{id}/lease")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Application>>> lease(@PathVariable UUID id, @RequestBody LeaseLink r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.linkLease(TenantContext.getTenantIdAsObject(), id, r.leaseId())));
    }

    @PostMapping("/clear-old")
    @PreAuthorize("hasAnyAuthority('PROPERTY_POPIA','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> clear() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(Map.of("removed", service.purgeOld(TenantContext.getTenantIdAsObject()))));
    }
}
