package za.co.handyflow.platform.warehousing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.warehousing.application.internal.WhseActivityBillingService;
import za.co.handyflow.platform.warehousing.dto.ActivityChargeRequest;
import za.co.handyflow.platform.warehousing.dto.ActivityRateRequest;
import za.co.handyflow.platform.warehousing.dto.ActivitySwitchRequest;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Activity billing (rate cards), part 1: a client's price list, the switch and manual charges. Nothing here reaches an invoice yet.
 * Prices and the switch need ADMIN or TARIFF_MANAGE; a manual charge needs ADMIN or BILLING_PREPARE. Every invoice still needs a second
 * person's approval. These prices do not go through the storage-tariff approval rule.
 */
@RestController
@RequestMapping("/api/v1/warehousing")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Activity billing", description = "Per-client price list for work done, and manual charges")
public class WhseActivityBillingController {

    private static final String READ = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String PRICES = "hasAnyAuthority('WAREHOUSING_ADMIN','WAREHOUSING_TARIFF_MANAGE')";
    private static final String CHARGES = "hasAnyAuthority('WAREHOUSING_ADMIN','WAREHOUSING_BILLING_PREPARE')";

    private final WhseActivityBillingService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/activity-billing")
    @PreAuthorize(READ)
    @Operation(summary = "Whether activity billing is on for the client, and its price list (every price ever set, newest first per event)")
    public ResponseEntity<ApiResponse<WhseActivityBillingService.Overview>> overview(@PathVariable UUID clientId) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.overview(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/activity-rates")
    @PreAuthorize(PRICES)
    @Operation(summary = "Add a price for an event, starting today or later. Prices are never edited; a new one replaces the old from its start day")
    public ResponseEntity<ApiResponse<Map<String, UUID>>> addRate(@PathVariable UUID clientId, @Valid @RequestBody ActivityRateRequest req) {
        featureGuard.requireModule("warehousing");
        UUID id = service.addRate(TenantContext.getTenantIdAsObject(), clientId, req.eventType(), req.unitPrice(), req.effectiveFrom(), req.note(), TenantContext.getCurrentUserId());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Price added", Map.of("id", id)));
    }

    @PutMapping("/clients/{clientId}/activity-billing")
    @PreAuthorize(PRICES)
    @Operation(summary = "Switch activity billing on or off for the client. Needs a reason. Off by default for every client")
    public ResponseEntity<ApiResponse<Void>> setSwitch(@PathVariable UUID clientId, @Valid @RequestBody ActivitySwitchRequest req) {
        featureGuard.requireModule("warehousing");
        service.setSwitch(TenantContext.getTenantIdAsObject(), clientId, Boolean.TRUE.equals(req.enabled()), req.reason(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @PostMapping("/clients/{clientId}/activity-charges")
    @PreAuthorize(CHARGES)
    @Operation(summary = "Add a manual charge for a named service (labelling, kitting, special handling). Only while activity billing is on for the client")
    public ResponseEntity<ApiResponse<Map<String, UUID>>> addCharge(@PathVariable UUID clientId, @Valid @RequestBody ActivityChargeRequest req) {
        featureGuard.requireModule("warehousing");
        UUID id = service.addManualCharge(TenantContext.getTenantIdAsObject(), clientId, req.description(), req.quantity(), req.unitPrice(), req.eventDate(), TenantContext.getCurrentUserId());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Charge added", Map.of("id", id)));
    }

    @GetMapping("/clients/{clientId}/activity-charges")
    @PreAuthorize(READ)
    @Operation(summary = "The client's activity charges, newest first (at most 500). billed=true or false filters")
    public ResponseEntity<ApiResponse<List<WhseActivityBillingService.ChargeRow>>> charges(@PathVariable UUID clientId, @RequestParam(required = false) Boolean billed) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.charges(TenantContext.getTenantIdAsObject(), clientId, billed)));
    }

    @GetMapping("/billing-invoices/{invoiceId}/activity-charges")
    @PreAuthorize(READ)
    @Operation(summary = "The activity charges that make up this invoice's handling fee, oldest first")
    public ResponseEntity<ApiResponse<List<WhseActivityBillingService.ChargeRow>>> invoiceCharges(@PathVariable UUID invoiceId) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.invoiceCharges(TenantContext.getTenantIdAsObject(), invoiceId)));
    }
}
