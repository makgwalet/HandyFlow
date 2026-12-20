package za.co.handyflow.platform.fleet.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fleet.application.internal.FleetImportService;
import za.co.handyflow.platform.fleet.dto.FleetImportDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@Tag(name = "Fleet - Import", description = "Bring vehicles and drivers in from a spreadsheet")
@RestController
@RequestMapping("/api/v1/fleet/import")
@RequiredArgsConstructor
public class FleetImportController {

    private final FleetImportService importService;
    private final FeatureGuard featureGuard;

    @PostMapping("/vehicles")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_VEHICLE_MANAGE')")
    @Operation(summary = "Import vehicles from CSV rows (500 at most). Set dryRun to check without creating anything",
            description = "A registration, VIN or engine number already on file, or repeated in the file, is skipped and reported, never overwritten. "
                    + "Rows with a problem are reported with the reason; the others are still created in one transaction.")
    public ResponseEntity<ApiResponse<FleetImportDtos.Result>> importVehicles(@Valid @RequestBody FleetImportDtos.VehicleRows request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(importService.importVehicles(TenantContext.getTenantIdAsObject(), request)));
    }

    @PostMapping("/drivers")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_DRIVER_MANAGE')")
    @Operation(summary = "Import drivers from CSV rows (500 at most). Set dryRun to check without creating anything",
            description = "A driver whose ID number or licence number is already on file, or repeated in the file, is skipped, never overwritten.")
    public ResponseEntity<ApiResponse<FleetImportDtos.Result>> importDrivers(@Valid @RequestBody FleetImportDtos.DriverRows request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(importService.importDrivers(TenantContext.getTenantIdAsObject(), request)));
    }
}
