package za.co.handyflow.platform.fleet.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fleet.application.internal.FineService;
import za.co.handyflow.platform.fleet.domain.model.FineStatus;
import za.co.handyflow.platform.fleet.dto.CreateFineRequest;
import za.co.handyflow.platform.fleet.dto.FineActionRequests;
import za.co.handyflow.platform.fleet.dto.FineResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.UserContext;

import java.util.UUID;

@Tag(name = "Fleet - Fines and AARTO")
@RestController
@RequestMapping("/api/v1/fleet/fines")
@RequiredArgsConstructor
public class FineController {

    private final FineService fineService;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Fines, newest offence first; filter by status, vehicle or driver")
    public ResponseEntity<ApiResponse<Page<FineResponse>>> list(
            @RequestParam(required = false) FineStatus status, @RequestParam(required = false) UUID vehicleId,
            @RequestParam(required = false) UUID driverId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(fineService.list(TenantContext.getTenantIdAsObject(), status, vehicleId, driverId, page, size)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    public ResponseEntity<ApiResponse<FineResponse>> get(@PathVariable UUID id) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(fineService.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_INCIDENT_MANAGE')")
    @Operation(summary = "Capture a fine. The driver is found from the trip log unless one is given")
    public ResponseEntity<ApiResponse<FineResponse>> capture(@Valid @RequestBody CreateFineRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Fine captured",
                fineService.capture(TenantContext.getTenantIdAsObject(), UserContext.getCurrentUserId(), request)));
    }

    @PutMapping("/{id}/driver")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_INCIDENT_MANAGE')")
    @Operation(summary = "Set who was driving, when the trip log did not show it or showed the wrong person")
    public ResponseEntity<ApiResponse<FineResponse>> assignDriver(@PathVariable UUID id, @Valid @RequestBody FineActionRequests.AssignDriver request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Driver set", fineService.assignDriver(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PostMapping("/{id}/nominate")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_INCIDENT_MANAGE')")
    @Operation(summary = "AARTO: name the driver so the notice moves to them. The driver is told by company email when they have an address")
    public ResponseEntity<ApiResponse<FineResponse>> nominate(@PathVariable UUID id, @Valid @RequestBody FineActionRequests.Nominate request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Driver nominated", fineService.nominate(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PostMapping("/{id}/representation")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_INCIDENT_MANAGE')")
    public ResponseEntity<ApiResponse<FineResponse>> lodgeRepresentation(@PathVariable UUID id) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Representation recorded", fineService.lodgeRepresentation(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/{id}/reopen")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_INCIDENT_MANAGE')")
    @Operation(summary = "A representation or nomination was refused: the fine is back with the company")
    public ResponseEntity<ApiResponse<FineResponse>> reopen(@PathVariable UUID id) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Fine reopened", fineService.reopen(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/{id}/stage")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_INCIDENT_MANAGE')")
    @Operation(summary = "AARTO: record a courtesy letter or enforcement order, with the extra fee printed on it")
    public ResponseEntity<ApiResponse<FineResponse>> moveStage(@PathVariable UUID id, @Valid @RequestBody FineActionRequests.MoveStage request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Stage recorded", fineService.moveStage(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PostMapping("/{id}/pay")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_INCIDENT_MANAGE')")
    @Operation(summary = "Record payment. The amount defaults to what is owed on the payment date (discount if still open)")
    public ResponseEntity<ApiResponse<FineResponse>> pay(@PathVariable UUID id, @Valid @RequestBody FineActionRequests.Pay request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Payment recorded", fineService.pay(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_INCIDENT_MANAGE')")
    public ResponseEntity<ApiResponse<FineResponse>> cancel(@PathVariable UUID id, @Valid @RequestBody FineActionRequests.Cancel request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Fine cancelled", fineService.cancel(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PutMapping("/{id}/recovery")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_INCIDENT_MANAGE')")
    @Operation(summary = "Whether the driver repays the fine, and how much has been recovered. The payroll deduction itself is made in HR")
    public ResponseEntity<ApiResponse<FineResponse>> recovery(@PathVariable UUID id, @Valid @RequestBody FineActionRequests.Recovery request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Recovery saved", fineService.recovery(TenantContext.getTenantIdAsObject(), id, request)));
    }
}
