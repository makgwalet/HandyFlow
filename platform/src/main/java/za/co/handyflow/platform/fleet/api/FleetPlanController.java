package za.co.handyflow.platform.fleet.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fleet.application.internal.FleetEntitlements;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@Tag(name = "Fleet - Plan and vehicle meter")
@RestController
@RequestMapping("/api/v1/fleet/plan")
@RequiredArgsConstructor
public class FleetPlanController {

    private final FleetEntitlements entitlements;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "The tenant's Fleet plan, active vehicles against the cap, trailers and implements, and what the plan includes")
    public ResponseEntity<ApiResponse<FleetEntitlements.Status>> plan() {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(entitlements.status(TenantContext.getTenantIdAsObject())));
    }
}
