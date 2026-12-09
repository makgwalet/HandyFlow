package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyAllocationService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyAllocationService.Preview;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/collections-agency/allocation")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Allocation")
public class CollAgencyAllocationController {

    private final CollAgencyAllocationService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/preview")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Proposed collector for each account that has none, spread by current workload. Changes nothing")
    public ResponseEntity<ApiResponse<Preview>> preview() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.preview(TenantContext.getTenantIdAsObject(), LocalDate.now())));
    }

    @PostMapping("/apply")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Assigns collectors to the accounts that still have none, using the same rule as the preview. Never moves an account that already has a collector")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> apply() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(Map.of("assigned", service.apply(TenantContext.getTenantIdAsObject(), LocalDate.now()))));
    }
}
