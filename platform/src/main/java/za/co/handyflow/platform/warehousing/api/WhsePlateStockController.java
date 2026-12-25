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
import za.co.handyflow.platform.warehousing.application.internal.WhsePlateStockService;

import java.math.BigDecimal;
import java.util.UUID;

/** What is recorded on a pallet licence plate. Recording stock changes no quantity; only the move action moves stock. */
@RestController
@RequestMapping("/api/v1/warehousing/plate-stock")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Plate contents", description = "Stock recorded on pallet licence plates")
public class WhsePlateStockController {

    private static final String READ = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String CHANGE = "hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private static final String MOVE = "hasAnyAuthority('WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private final WhsePlateStockService service;
    private final FeatureGuard featureGuard;

    public record LineRequest(@NotNull UUID inventoryId, @NotNull BigDecimal qty) {}
    public record MoveRequest(@NotNull UUID toLocationId) {}

    @GetMapping("/{plateId}")
    @PreAuthorize(READ)
    @Operation(summary = "What is recorded on a plate, with what is on hand for each stock line")
    public ResponseEntity<ApiResponse<WhsePlateStockService.Contents>> contents(@PathVariable UUID plateId) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.contents(TenantContext.getTenantIdAsObject(), plateId)));
    }

    @GetMapping("/by-number/{plateNumber}")
    @PreAuthorize(READ)
    @Operation(summary = "Look a plate up from its printed number")
    public ResponseEntity<ApiResponse<WhsePlateStockService.Contents>> byNumber(@PathVariable String plateNumber) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.byNumber(TenantContext.getTenantIdAsObject(), plateNumber)));
    }

    @PutMapping("/{plateId}/lines")
    @PreAuthorize(CHANGE)
    @Operation(summary = "Record how much of a stock line is on the plate (one location per plate; not more than is on hand and not on another plate). Audited. Stock is not moved by recording it")
    public ResponseEntity<ApiResponse<WhsePlateStockService.Contents>> setLine(@PathVariable UUID plateId, @Valid @RequestBody LineRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.setLine(TenantContext.getTenantIdAsObject(), plateId, req.inventoryId(), req.qty(), TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/{plateId}/lines/{inventoryId}")
    @PreAuthorize(CHANGE)
    @Operation(summary = "Take a stock line off the plate. Audited. Stock is not moved by recording it")
    public ResponseEntity<ApiResponse<WhsePlateStockService.Contents>> removeLine(@PathVariable UUID plateId, @PathVariable UUID inventoryId) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Removed", service.removeLine(TenantContext.getTenantIdAsObject(), plateId, inventoryId, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{plateId}/move")
    @PreAuthorize(MOVE)
    @Operation(summary = "Move the plate and all its stock to another location of its warehouse, or move nothing. Each line is a TRANSFER in the stock ledger. Audited")
    public ResponseEntity<ApiResponse<WhsePlateStockService.Contents>> move(@PathVariable UUID plateId, @Valid @RequestBody MoveRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Moved", service.move(TenantContext.getTenantIdAsObject(), plateId, req.toLocationId(), TenantContext.getCurrentUserId())));
    }
}
