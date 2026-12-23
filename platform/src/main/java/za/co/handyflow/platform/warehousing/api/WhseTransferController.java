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
import za.co.handyflow.platform.warehousing.application.internal.WhseTransferService;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Transfer orders: stock moving between two warehouses of the company, in transit in between. */
@RestController
@RequestMapping("/api/v1/warehousing/transfer-orders")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Transfer orders", description = "Move stock between two warehouses, with the stock in transit in between")
public class WhseTransferController {

    private static final String READ = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String SEND = "hasAnyAuthority('WAREHOUSING_DISPATCH','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String ARRIVE = "hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private final WhseTransferService service;
    private final FeatureGuard featureGuard;

    public record LineRequest(@NotNull UUID itemId, UUID lotId, @NotNull UUID fromLocationId, @NotNull BigDecimal qty) {}
    public record CreateRequest(@NotNull UUID clientId, @NotNull UUID fromWarehouseId, @NotNull UUID toWarehouseId, String notes, @NotNull List<@Valid LineRequest> lines) {}
    public record ArriveRequest(@NotNull BigDecimal qty, @NotNull UUID locationId) {}

    @GetMapping
    @PreAuthorize(READ)
    @Operation(summary = "Transfer orders, newest first (at most 200), optionally only one status: DRAFT, IN_TRANSIT, RECEIVED or CANCELLED")
    public ResponseEntity<ApiResponse<List<WhseTransferService.Summary>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/in-transit")
    @PreAuthorize(READ)
    @Operation(summary = "Stock that has left one warehouse and has not yet arrived anywhere, line by line")
    public ResponseEntity<ApiResponse<List<WhseTransferService.OnTheWay>>> inTransit() {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.inTransit(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    @Operation(summary = "One transfer order with its lines and how much of each is still on the way")
    public ResponseEntity<ApiResponse<WhseTransferService.Detail>> get(@PathVariable UUID id) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping
    @PreAuthorize(SEND)
    @Operation(summary = "Draft a transfer between two different warehouses. Nothing moves until it is dispatched. Good, unallocated stock only; serial-tracked items are refused")
    public ResponseEntity<ApiResponse<WhseTransferService.Detail>> create(@Valid @RequestBody CreateRequest req) {
        featureGuard.requireModule("warehousing");
        List<WhseTransferService.NewLine> lines = req.lines().stream().map(l -> new WhseTransferService.NewLine(l.itemId(), l.lotId(), l.fromLocationId(), l.qty())).toList();
        return ResponseEntity.ok(ApiResponse.success("Transfer drafted", service.create(TenantContext.getTenantIdAsObject(), req.clientId(), req.fromWarehouseId(),
                req.toWarehouseId(), req.notes(), lines, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/dispatch")
    @PreAuthorize(SEND)
    @Operation(summary = "Send a draft: the stock leaves the source locations (one ledger row out per line) and is in transit. All or nothing")
    public ResponseEntity<ApiResponse<WhseTransferService.Detail>> dispatch(@PathVariable UUID id) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Dispatched", service.dispatch(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/lines/{lineId}/receive")
    @PreAuthorize(ARRIVE)
    @Operation(summary = "Receive some or all of a line at a location of the destination warehouse (one ledger row in)")
    public ResponseEntity<ApiResponse<WhseTransferService.Detail>> receive(@PathVariable UUID id, @PathVariable UUID lineId, @Valid @RequestBody ArriveRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Received", service.receive(TenantContext.getTenantIdAsObject(), id, lineId, req.qty(), req.locationId(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/lines/{lineId}/send-back")
    @PreAuthorize(ARRIVE)
    @Operation(summary = "Put the missing remainder of a line back at a location of the source warehouse (one ledger row in). Nothing is written off")
    public ResponseEntity<ApiResponse<WhseTransferService.Detail>> sendBack(@PathVariable UUID id, @PathVariable UUID lineId, @Valid @RequestBody ArriveRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Sent back", service.sendBack(TenantContext.getTenantIdAsObject(), id, lineId, req.qty(), req.locationId(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(SEND)
    @Operation(summary = "Cancel a draft. A transfer that has been dispatched cannot be cancelled: receive the stock or send it back")
    public ResponseEntity<ApiResponse<WhseTransferService.Detail>> cancel(@PathVariable UUID id) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Cancelled", service.cancel(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
