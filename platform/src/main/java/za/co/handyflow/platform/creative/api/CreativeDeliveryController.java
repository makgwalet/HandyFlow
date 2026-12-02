package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeDeliveryService;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative/jobs/{jobId}/delivery-packages")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Delivery packages shared with clients by expiring link")
public class CreativeDeliveryController {

    private final CreativeDeliveryService delivery;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    public ResponseEntity<ApiResponse<List<DeliveryResponse>>> list(@PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(delivery.list(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Share job deliverables and/or pinned asset versions through an expiring link, optionally emailed to the client")
    public ResponseEntity<ApiResponse<DeliveryResponse>> create(@PathVariable UUID jobId, @Valid @RequestBody CreateDeliveryRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(delivery.create(TenantContext.getTenantIdAsObject(), jobId, req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/revoke")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Withdraw a link so it stops working at once")
    public ResponseEntity<ApiResponse<DeliveryResponse>> revoke(@PathVariable UUID jobId, @PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(delivery.revoke(TenantContext.getTenantIdAsObject(), jobId, id)));
    }

    @PostMapping("/{id}/extend")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<DeliveryResponse>> extend(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody ExtendDeliveryRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(delivery.extend(TenantContext.getTenantIdAsObject(), jobId, id, req.expiresInDays())));
    }
}
