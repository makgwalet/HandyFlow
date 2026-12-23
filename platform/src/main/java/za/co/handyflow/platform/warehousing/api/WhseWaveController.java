package za.co.handyflow.platform.warehousing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.warehousing.application.internal.WhseWaveService;

import java.util.List;
import java.util.UUID;

/** Pick waves: pending orders of one client started together and walked as one combined pick list. */
@RestController
@RequestMapping("/api/v1/warehousing/pick-waves")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Pick waves", description = "Group orders into a wave with one combined pick list")
public class WhseWaveController {

    private static final String READ = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String WORK = "hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private final WhseWaveService service;
    private final FeatureGuard featureGuard;

    public record CreateRequest(@NotNull UUID clientId, @NotNull List<UUID> orderIds, String notes, Boolean allowPartial) {}
    public record OrdersRequest(@NotNull List<UUID> orderIds) {}

    @GetMapping
    @PreAuthorize(READ)
    @Operation(summary = "Waves, newest first (at most 200), optionally only one status: DRAFT, RELEASED or CANCELLED")
    public ResponseEntity<ApiResponse<List<WhseWaveService.Summary>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    @Operation(summary = "One wave: its orders, the units wanted per item and, once released, the combined pick list in walking order")
    public ResponseEntity<ApiResponse<WhseWaveService.Detail>> get(@PathVariable UUID id) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/{id}/cluster")
    @PreAuthorize(READ)
    @Operation(summary = "A released wave laid out for cluster picking: one walk, one tote per order, the quantity for each tote at each stop. A guide only; picks are still confirmed per order")
    public ResponseEntity<ApiResponse<WhseWaveService.Cluster>> cluster(@PathVariable UUID id) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.cluster(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping
    @PreAuthorize(WORK)
    @Operation(summary = "Make a draft wave from 1 to 50 pending orders of one client. Nothing is allocated yet")
    public ResponseEntity<ApiResponse<WhseWaveService.Detail>> create(@Valid @RequestBody CreateRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Wave created", service.create(TenantContext.getTenantIdAsObject(), req.clientId(), req.orderIds(), req.notes(),
                Boolean.TRUE.equals(req.allowPartial()), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/orders")
    @PreAuthorize(WORK)
    @Operation(summary = "Add pending orders of the same client to a draft wave")
    public ResponseEntity<ApiResponse<WhseWaveService.Detail>> addOrders(@PathVariable UUID id, @Valid @RequestBody OrdersRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.addOrders(TenantContext.getTenantIdAsObject(), id, req.orderIds(), TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/{id}/orders/{orderId}")
    @PreAuthorize(WORK)
    @Operation(summary = "Take one order out of a draft wave (the wave keeps at least one)")
    public ResponseEntity<ApiResponse<WhseWaveService.Detail>> removeOrder(@PathVariable UUID id, @PathVariable UUID orderId) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.removeOrder(TenantContext.getTenantIdAsObject(), id, orderId, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/release")
    @PreAuthorize(WORK)
    @Operation(summary = "Start picking for every order in the draft wave, with the same allocation as starting each by hand. All or nothing")
    public ResponseEntity<ApiResponse<WhseWaveService.Detail>> release(@PathVariable UUID id) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Wave released", service.release(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(WORK)
    @Operation(summary = "Cancel a draft wave. Its orders stay pending and can join another wave")
    public ResponseEntity<ApiResponse<WhseWaveService.Detail>> cancel(@PathVariable UUID id) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Wave cancelled", service.cancel(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
