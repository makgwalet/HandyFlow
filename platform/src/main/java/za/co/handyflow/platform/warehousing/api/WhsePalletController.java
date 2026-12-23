package za.co.handyflow.platform.warehousing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.warehousing.application.internal.WhsePalletService;

import java.util.UUID;

/** How many pallets arrived on an inbound shipment. Recording it charges nothing by itself; see the activity billing prices. */
@RestController
@RequestMapping("/api/v1/warehousing")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Pallets received", description = "The pallet count on an inbound shipment")
public class WhsePalletController {

    private static final String READ = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String WRITE = "hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private final WhsePalletService service;
    private final FeatureGuard featureGuard;

    public record PalletsRequest(@NotNull @Min(0) @Max(9999) Integer pallets) {}

    @GetMapping("/inbound-shipments/{id}/pallets")
    @PreAuthorize(READ)
    @Operation(summary = "The pallet count recorded on a shipment (null when none), and whether a pallet charge has already been written for it")
    public ResponseEntity<ApiResponse<WhsePalletService.Pallets>> get(@PathVariable UUID id) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/inbound-shipments/{id}/pallets")
    @PreAuthorize(WRITE)
    @Operation(summary = "Record how many pallets arrived (0 to 9999). Not on a cancelled shipment, and not once a pallet charge has been written for it. Audited")
    public ResponseEntity<ApiResponse<WhsePalletService.Pallets>> set(@PathVariable UUID id, @Valid @RequestBody PalletsRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Pallets recorded", service.set(TenantContext.getTenantIdAsObject(), id, req.pallets(), TenantContext.getCurrentUserId())));
    }
}
