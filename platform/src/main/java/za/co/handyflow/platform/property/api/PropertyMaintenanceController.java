package za.co.handyflow.platform.property.api;

import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.ListPage;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropPortalAccountService;
import za.co.handyflow.platform.property.dto.PortalAccountDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Staff view of maintenance requests tenants send from the portal. */
@RestController
@RequestMapping("/api/v1/property/maintenance")
@RequiredArgsConstructor
@Tag(name = "Property maintenance requests")
public class PropertyMaintenanceController {

    private final PropPortalAccountService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<MaintenanceRow>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.staffList(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/page")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<ListPage<MaintenanceRow>>> page(@RequestParam(required = false) String status, ListRequest ask) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.staffPage(TenantContext.getTenantIdAsObject(), status, ask)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    public ResponseEntity<ApiResponse<MaintenanceRow>> update(@PathVariable UUID id, @Valid @RequestBody MaintenanceUpdate u) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Updated", service.staffUpdate(TenantContext.getTenantIdAsObject(), id, u)));
    }
}
