package za.co.handyflow.platform.agriculture.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.agriculture.application.internal.AgAreaOutlineService;
import za.co.handyflow.platform.agriculture.application.internal.AgFarmBoundaryService;
import za.co.handyflow.platform.agriculture.dto.AreaOutlineDtos;
import za.co.handyflow.platform.agriculture.dto.AreaOutlineDtos.Boundary;
import za.co.handyflow.platform.agriculture.dto.AreaOutlineDtos.Outline;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/agriculture")
@RequiredArgsConstructor
@Tag(name = "Agriculture - Area outlines", description = "The shape of a field or camp on the map")
public class AgAreaOutlineController {

    private final AgAreaOutlineService outlineService;
    private final AgFarmBoundaryService boundaryService;
    private final FeatureGuard featureGuard;

    @GetMapping("/farms/{farmId}/area-outlines")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ')")
    @Operation(summary = "Every drawn outline on the farm, with the area's name and sizes")
    public ResponseEntity<ApiResponse<List<Outline>>> forFarm(@PathVariable UUID farmId) {
        featureGuard.requireModule("agriculture");
        return ResponseEntity.ok(ApiResponse.success(outlineService.forFarm(TenantContext.getTenantIdAsObject(), farmId)));
    }

    @PutMapping("/production-areas/{id}/outline")
    @PreAuthorize("hasAuthority('AGRICULTURE_FARM_SETUP_MANAGE')")
    @Operation(summary = "Draw or replace the outline of a production area")
    public ResponseEntity<ApiResponse<Outline>> save(@PathVariable UUID id, @RequestBody AreaOutlineDtos.Save request) {
        featureGuard.requireModule("agriculture");
        return ResponseEntity.ok(ApiResponse.success("Outline saved", outlineService.save(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @DeleteMapping("/production-areas/{id}/outline")
    @PreAuthorize("hasAuthority('AGRICULTURE_FARM_SETUP_MANAGE')")
    @Operation(summary = "Remove the outline of a production area (the area itself stays)")
    public ResponseEntity<ApiResponse<Void>> remove(@PathVariable UUID id) {
        featureGuard.requireModule("agriculture");
        outlineService.remove(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Outline removed", null));
    }

    @GetMapping("/farms/{farmId}/boundary")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ')")
    @Operation(summary = "The outline of the whole farm, or nothing when none is drawn")
    public ResponseEntity<ApiResponse<Boundary>> boundary(@PathVariable UUID farmId) {
        featureGuard.requireModule("agriculture");
        return ResponseEntity.ok(ApiResponse.success(boundaryService.get(TenantContext.getTenantIdAsObject(), farmId)));
    }

    @PutMapping("/farms/{farmId}/boundary")
    @PreAuthorize("hasAuthority('AGRICULTURE_FARM_SETUP_MANAGE')")
    @Operation(summary = "Draw or replace the outline of the whole farm")
    public ResponseEntity<ApiResponse<Boundary>> saveBoundary(@PathVariable UUID farmId, @RequestBody AreaOutlineDtos.Save request) {
        featureGuard.requireModule("agriculture");
        return ResponseEntity.ok(ApiResponse.success("Boundary saved", boundaryService.save(TenantContext.getTenantIdAsObject(), farmId, request)));
    }

    @DeleteMapping("/farms/{farmId}/boundary")
    @PreAuthorize("hasAuthority('AGRICULTURE_FARM_SETUP_MANAGE')")
    @Operation(summary = "Remove the outline of the whole farm (the farm itself stays)")
    public ResponseEntity<ApiResponse<Void>> removeBoundary(@PathVariable UUID farmId) {
        featureGuard.requireModule("agriculture");
        boundaryService.remove(TenantContext.getTenantIdAsObject(), farmId);
        return ResponseEntity.ok(ApiResponse.success("Boundary removed", null));
    }
}
