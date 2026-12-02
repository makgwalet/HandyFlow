package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreCostingRules;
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

    private static boolean seesMoney(Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "CREATIVE_FINANCE".equals(a.getAuthority()));
    }

    /** People without CREATIVE_FINANCE get hours and notes but no rates, costs, quote or margin. */
    private static CostingResponse view(Authentication auth, CostingResponse r) {
        return seesMoney(auth) ? r : CreCostingRules.withoutMoney(r);
    }

    /** Only finance sets a rate on an entry; for anyone else the entry takes the job's default (or keeps the rate it had). */
    private static TimeEntryRequest allowed(Authentication auth, TimeEntryRequest r) {
        return seesMoney(auth) ? r : new TimeEntryRequest(r.taskId(), r.userId(), r.workDate(), r.hours(), null, r.description(), r.billable());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "Time entries, other costs and the money summary (excluding VAT) for a job")
    public ResponseEntity<ApiResponse<CostingResponse>> get(@PathVariable UUID jobId, Authentication auth) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(view(auth, costing.get(TenantContext.getTenantIdAsObject(), jobId))));
    }

    @PutMapping("/rate")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "Set or clear the job's default hourly cost rate, used for time entries that name no rate")
    public ResponseEntity<ApiResponse<CostingResponse>> setRate(@PathVariable UUID jobId, @Valid @RequestBody HourlyRateRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(costing.setDefaultRate(TenantContext.getTenantIdAsObject(), jobId, req.rate())));
    }

    @PostMapping("/time")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<CostingResponse>> addTime(@PathVariable UUID jobId, @Valid @RequestBody TimeEntryRequest req, Authentication auth) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(view(auth, costing.addTime(TenantContext.getTenantIdAsObject(), jobId, allowed(auth, req), TenantContext.getCurrentUserId()))));
    }

    @PutMapping("/time/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<CostingResponse>> updateTime(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody TimeEntryRequest req, Authentication auth) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(view(auth, costing.updateTime(TenantContext.getTenantIdAsObject(), jobId, id, allowed(auth, req)))));
    }

    @DeleteMapping("/time/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<CostingResponse>> deleteTime(@PathVariable UUID jobId, @PathVariable UUID id, Authentication auth) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(view(auth, costing.deleteTime(TenantContext.getTenantIdAsObject(), jobId, id))));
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
