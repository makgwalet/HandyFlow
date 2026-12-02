package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeScopeService;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative/jobs/{jobId}")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Revision rounds and scope changes of a job")
public class CreativeScopeController {

    private final CreativeScopeService scope;
    private final FeatureGuard featureGuard;

    @GetMapping("/revisions")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "Revision rounds taken, against the allowance in the quote")
    public ResponseEntity<ApiResponse<RevisionsResponse>> revisions(@PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(scope.revisions(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @GetMapping("/scope-changes")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    public ResponseEntity<ApiResponse<ScopeChangeResponse>> list(@PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(scope.list(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @PostMapping("/scope-changes")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<ScopeChangeResponse>> create(@PathVariable UUID jobId, @Valid @RequestBody ScopeChangeRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(scope.create(TenantContext.getTenantIdAsObject(), jobId, req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/scope-changes/{id}/approve")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    @Operation(summary = "Record that the client agreed to the extra work; its price then counts as revenue in costing")
    public ResponseEntity<ApiResponse<ScopeChangeResponse>> approve(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody(required = false) DecisionRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(scope.approve(TenantContext.getTenantIdAsObject(), jobId, id, req == null ? null : req.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/scope-changes/{id}/reject")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<ScopeChangeResponse>> reject(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody(required = false) DecisionRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(scope.reject(TenantContext.getTenantIdAsObject(), jobId, id, req == null ? null : req.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/scope-changes/{id}/withdraw")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<ScopeChangeResponse>> withdraw(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody(required = false) DecisionRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(scope.withdraw(TenantContext.getTenantIdAsObject(), jobId, id, req == null ? null : req.note(), TenantContext.getCurrentUserId())));
    }
}
