package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeRetainerService;
import za.co.handyflow.platform.creative.dto.BillRetainerRequest;
import za.co.handyflow.platform.creative.dto.RetainerRequest;
import za.co.handyflow.platform.creative.dto.RetainerResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative/retainers")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Monthly retainers")
public class CreativeRetainerController {

    private final CreativeRetainerService retainers;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<List<RetainerResponse>>> list() {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(retainers.list(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<RetainerResponse>> get(@PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(retainers.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<RetainerResponse>> create(@Valid @RequestBody RetainerRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(retainers.create(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "Change a retainer. Months already invoiced keep the figures they were billed on.")
    public ResponseEntity<ApiResponse<RetainerResponse>> update(@PathVariable UUID id, @Valid @RequestBody RetainerRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(retainers.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/{id}/jobs/{jobId}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "Make a job part of the retainer so its logged time counts against the included hours")
    public ResponseEntity<ApiResponse<RetainerResponse>> link(@PathVariable UUID id, @PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(retainers.linkJob(TenantContext.getTenantIdAsObject(), id, jobId)));
    }

    @DeleteMapping("/{id}/jobs/{jobId}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<RetainerResponse>> unlink(@PathVariable UUID id, @PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(retainers.unlinkJob(TenantContext.getTenantIdAsObject(), id, jobId)));
    }

    @PostMapping("/{id}/bill")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "Raise the draft invoice for one finished month. A month can be invoiced once. Nothing is issued here.")
    public ResponseEntity<ApiResponse<RetainerResponse>> bill(@PathVariable UUID id, @Valid @RequestBody BillRetainerRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(retainers.bill(TenantContext.getTenantIdAsObject(), id, req.period(), TenantContext.getCurrentUserId())));
    }
}
