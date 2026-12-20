package za.co.handyflow.platform.fleet.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fleet.application.internal.TelematicsOdometerService;
import za.co.handyflow.platform.fleet.dto.OdometerSyncDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.UserContext;

@Tag(name = "Fleet - Tracker odometer sync")
@RestController
@RequestMapping("/api/v1/fleet/telematics/odometer-sync")
@RequiredArgsConstructor
public class TelematicsOdometerController {

    private final TelematicsOdometerService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Whether tracker odometers update the vehicles, and the vehicles whose tracker reading is not being used")
    public ResponseEntity<ApiResponse<OdometerSyncDtos.Status>> status() {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(service.status(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('FLEET_ADMIN')")
    @Operation(summary = "Switch tracker odometer sync on or off and set the largest jump accepted in one reading")
    public ResponseEntity<ApiResponse<OdometerSyncDtos.Status>> update(@Valid @RequestBody OdometerSyncDtos.Update request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Odometer sync saved",
                service.update(TenantContext.getTenantIdAsObject(), UserContext.getCurrentUserId(), request)));
    }
}
