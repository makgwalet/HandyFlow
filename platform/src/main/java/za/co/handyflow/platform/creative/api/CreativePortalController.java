package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativePortalService;
import za.co.handyflow.platform.creative.dto.PortalResponse;
import za.co.handyflow.platform.creative.dto.PortalSettingsRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative/jobs/{jobId}/portal")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "The client's page for a job")
public class CreativePortalController {

    private final CreativePortalService portal;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')") // the response holds the secret link
    @Operation(summary = "The job's working client link, or null when it has none")
    public ResponseEntity<ApiResponse<PortalResponse>> get(@PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(portal.current(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    @Operation(summary = "Make a new client link. A link that already works is withdrawn.")
    public ResponseEntity<ApiResponse<PortalResponse>> create(@PathVariable UUID jobId, @RequestBody(required = false) PortalSettingsRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(portal.create(TenantContext.getTenantIdAsObject(), jobId, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    @Operation(summary = "Change what the link allows or how long it lasts")
    public ResponseEntity<ApiResponse<PortalResponse>> update(@PathVariable UUID jobId, @RequestBody PortalSettingsRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(portal.update(TenantContext.getTenantIdAsObject(), jobId, req)));
    }

    @DeleteMapping
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    @Operation(summary = "Withdraw the client link at once")
    public ResponseEntity<Void> revoke(@PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        portal.revoke(TenantContext.getTenantIdAsObject(), jobId);
        return ResponseEntity.noContent().build();
    }
}
