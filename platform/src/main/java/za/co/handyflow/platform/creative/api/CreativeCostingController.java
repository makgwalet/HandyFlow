package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeCostingService;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative/jobs/{jobId}/costing")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Time, costs and margin of a job")
public class CreativeCostingController {

    private final CreativeCostingService costing;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "Time entries, other costs and the money summary (excluding VAT) for a job")
    public ResponseEntity<ApiResponse<CostingResponse>> get(@PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(costing.get(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @PutMapping("/rate")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "Set or clear the job's default hourly cost rate, used for time entries that name no rate")
    public ResponseEntity<ApiResponse<CostingResponse>> setRate(@PathVariable UUID jobId, @Valid @RequestBody HourlyRateRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(costing.setDefaultRate(TenantContext.getTenantIdAsObject(), jobId, req.rate())));
    }

    @PostMapping("/time")
    @PreAuthorize("hasAuthority('CREATIVE_MANAGE')")
    public ResponseEntity<ApiResponse<CostingResponse>> addTime(@PathVariable UUID jobId, @Valid @RequestBody TimeEntryRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(costing.addTime(TenantContext.getTenantIdAsObject(), jobId, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/time/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_MANAGE')")
    public ResponseEntity<ApiResponse<CostingResponse>> updateTime(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody TimeEntryRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(costing.updateTime(TenantContext.getTenantIdAsObject(), jobId, id, req)));
    }

    @DeleteMapping("/time/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_MANAGE')")
    public ResponseEntity<ApiResponse<CostingResponse>> deleteTime(@PathVariable UUID jobId, @PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(costing.deleteTime(TenantContext.getTenantIdAsObject(), jobId, id)));
    }

    @PostMapping("/costs")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<CostingResponse>> addCost(@PathVariable UUID jobId, @Valid @RequestBody JobCostRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(costing.addCost(TenantContext.getTenantIdAsObject(), jobId, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/costs/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<CostingResponse>> updateCost(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody JobCostRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(costing.updateCost(TenantContext.getTenantIdAsObject(), jobId, id, req)));
    }

    @DeleteMapping("/costs/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<CostingResponse>> deleteCost(@PathVariable UUID jobId, @PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(costing.deleteCost(TenantContext.getTenantIdAsObject(), jobId, id)));
    }
}
