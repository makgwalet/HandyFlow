package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyDisputeService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyDisputeService.DisputeView;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Disputes on debtor accounts: raise, resolve, list, and the optional hold on new payment plans. */
@RestController
@RequestMapping("/api/v1/collections-agency")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Disputes")
public class CollAgencyDisputeController {

    public record RaiseDisputeBody(LocalDate raisedDate, String raisedVia, String reason) {}
    public record ResolveDisputeBody(String outcome, String note) {}
    public record HoldSetting(boolean holdEnforced) {}

    private final CollAgencyDisputeService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/debtor-accounts/{id}/disputes")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Record a dispute on this account. Moves the account to DISPUTED")
    public ResponseEntity<ApiResponse<DisputeView>> raise(@PathVariable UUID id, @RequestBody RaiseDisputeBody body) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Dispute recorded",
                service.raise(TenantContext.getTenantIdAsObject(), id, body.raisedDate(), body.raisedVia(), body.reason(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/debtor-accounts/{id}/disputes")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<DisputeView>>> forAccount(@PathVariable UUID id) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.forAccount(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/disputes/{disputeId}/resolve")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Resolve a dispute: DEBT_STANDS puts the account back where it was, RETURNED_TO_CLIENT returns it to the client. A note is required")
    public ResponseEntity<ApiResponse<DisputeView>> resolve(@PathVariable UUID disputeId, @RequestBody ResolveDisputeBody body) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Dispute resolved",
                service.resolve(TenantContext.getTenantIdAsObject(), disputeId, body.outcome(), body.note(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/disputes/open")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Every open dispute, oldest first")
    public ResponseEntity<ApiResponse<List<DisputeView>>> open() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.open(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/dispute-settings")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<HoldSetting>> settings() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(new HoldSetting(service.holdEnforced(TenantContext.getTenantIdAsObject()))));
    }

    @PutMapping("/dispute-settings")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Switch the hold on or off. When on, no new payment plan can be agreed on an account with an open dispute. Off by default")
    public ResponseEntity<ApiResponse<HoldSetting>> saveSettings(@RequestBody HoldSetting body) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Setting saved",
                new HoldSetting(service.saveHoldEnforced(TenantContext.getTenantIdAsObject(), body.holdEnforced()))));
    }
}
