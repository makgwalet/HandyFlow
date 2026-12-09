package za.co.handyflow.platform.debtcollection.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.debtcollection.application.internal.SettlementService;
import za.co.handyflow.platform.debtcollection.application.internal.SettlementService.Offer;
import za.co.handyflow.platform.debtcollection.application.internal.SettlementService.PendingRow;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Settlement offers: a manager proposes, a different supervisor decides. Records and tracks only; changes no balance. */
@RestController
@RequestMapping("/api/v1/debtcollection")
@RequiredArgsConstructor
@Tag(name = "Debt Collection - Settlement offers")
public class SettlementController {

    public record CreateBody(BigDecimal offeredAmount, LocalDate validUntil, String reason) {}
    public record NoteBody(String note) {}

    private final SettlementService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/cases/{caseId}/settlement-offers")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Propose a settlement: the debtor pays a lower amount in full and final settlement. A different supervisor must approve it")
    public ResponseEntity<ApiResponse<Offer>> create(@PathVariable UUID caseId, @RequestBody CreateBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Offer made",
                service.request(TenantContext.getTenantIdAsObject(), caseId, b.offeredAmount(), b.validUntil(), b.reason(), TenantContext.getCurrentUserId(), LocalDate.now())));
    }

    @GetMapping("/cases/{caseId}/settlement-offers")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_READ','DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<List<Offer>>> forCase(@PathVariable UUID caseId) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.forCase(TenantContext.getTenantIdAsObject(), caseId, LocalDate.now())));
    }

    @GetMapping("/settlement-offers/pending")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Offers waiting for a decision, with case number and debtor, oldest first")
    public ResponseEntity<ApiResponse<List<PendingRow>>> pending() {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.pending(TenantContext.getTenantIdAsObject(), LocalDate.now())));
    }

    @PostMapping("/settlement-offers/{id}/approve")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Approve the offer. The person who made it cannot approve it unless nobody else could. Changes no balance")
    public ResponseEntity<ApiResponse<Offer>> approve(@PathVariable UUID id, @RequestBody(required = false) NoteBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success("Approved", service.approve(TenantContext.getTenantIdAsObject(), id, b == null ? null : b.note(), TenantContext.getCurrentUserId(), LocalDate.now())));
    }

    @PostMapping("/settlement-offers/{id}/reject")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<Offer>> reject(@PathVariable UUID id, @RequestBody NoteBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success("Declined", service.reject(TenantContext.getTenantIdAsObject(), id, b.note(), TenantContext.getCurrentUserId(), LocalDate.now())));
    }

    @PostMapping("/settlement-offers/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Withdraw a waiting offer. Only the person who made it can")
    public ResponseEntity<ApiResponse<Offer>> cancel(@PathVariable UUID id) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success("Cancelled", service.cancel(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), LocalDate.now())));
    }

    @PostMapping("/settlement-offers/{id}/close")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "End an approved offer (terms met, expired or withdrawn) so another can be made")
    public ResponseEntity<ApiResponse<Offer>> close(@PathVariable UUID id, @RequestBody(required = false) NoteBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success("Closed", service.close(TenantContext.getTenantIdAsObject(), id, b == null ? null : b.note(), TenantContext.getCurrentUserId(), LocalDate.now())));
    }
}
