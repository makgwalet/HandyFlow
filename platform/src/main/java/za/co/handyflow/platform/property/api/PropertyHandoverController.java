package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyHandoverService;
import za.co.handyflow.platform.property.application.internal.PropertyHandoverService.Handover;
import za.co.handyflow.platform.property.application.internal.PropertyHandoverService.Pack;
import za.co.handyflow.platform.property.application.internal.PropertyHandoverService.Request;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Handing an arrears lease to a collector or attorney (PR-24). */
@RestController
@RequestMapping("/api/v1/property/leases/{leaseId}/collection-handover")
@RequiredArgsConstructor
@Tag(name = "Property collection hand-over")
public class PropertyHandoverController {

    private final PropertyHandoverService service;
    private final FeatureGuard featureGuard;

    public record CloseRequest(boolean settled, String note) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Handover>>> list(@PathVariable UUID leaseId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), leaseId)));
    }

    @GetMapping("/pack")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Pack>> pack(@PathVariable UUID leaseId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.pack(TenantContext.getTenantIdAsObject(), leaseId)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Handover>> handOver(@PathVariable UUID leaseId, @RequestBody Request req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Handed over", service.handOver(TenantContext.getTenantIdAsObject(), leaseId, req, user())));
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Handover>>> close(@PathVariable UUID leaseId, @PathVariable UUID id, @RequestBody CloseRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.close(TenantContext.getTenantIdAsObject(), leaseId, id, req.settled(), req.note())));
    }
}
