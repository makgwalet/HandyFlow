package za.co.handyflow.platform.warehousing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.warehousing.application.internal.WhseManualAllocationService;
import za.co.handyflow.platform.warehousing.dto.ManualAllocationRequest;

import java.util.UUID;

/**
 * Choosing stock for one order line by hand. Automatic first-expiry-first-out allocation stays the normal path; this lets a person with
 * ALLOCATE_MANUAL (or MANAGE or ADMIN) replace one line's allocation while the order is being picked and before picking has started.
 */
@RestController
@RequestMapping("/api/v1/warehousing")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Manual allocation", description = "Choose which stock fills an order line")
public class WhseManualAllocationController {

    private static final String READ = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String CHOOSE = "hasAnyAuthority('WAREHOUSING_ALLOCATE_MANUAL','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private final WhseManualAllocationService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/outbound-orders/{id}/lines/{lineId}/allocation-options")
    @PreAuthorize(READ)
    @Operation(summary = "The positions a line could be filled from, first expiry first, with whether each can be chosen and whether the line can be changed now")
    public ResponseEntity<ApiResponse<WhseManualAllocationService.Options>> options(@PathVariable UUID id, @PathVariable UUID lineId) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.options(TenantContext.getTenantIdAsObject(), id, lineId)));
    }

    @PostMapping("/outbound-orders/{id}/lines/{lineId}/manual-allocation")
    @PreAuthorize(CHOOSE)
    @Operation(summary = "Replace one line's allocation with positions the person chooses. Order must be PICKING with no picking started. The pieces must add up to what the line ships; stock automatic allocation would refuse is refused. Needs a reason; audited")
    public ResponseEntity<ApiResponse<Void>> allocate(@PathVariable UUID id, @PathVariable UUID lineId, @Valid @RequestBody ManualAllocationRequest req) {
        featureGuard.requireModule("warehousing");
        service.allocate(TenantContext.getTenantIdAsObject(), id, lineId,
                req.pieces().stream().map(p -> new WhseManualAllocationService.PieceInput(p.inventoryId(), p.qty())).toList(),
                req.reason(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Stock chosen for the line", (Void) null));
    }
}
