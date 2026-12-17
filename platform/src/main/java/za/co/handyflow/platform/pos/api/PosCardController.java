package za.co.handyflow.platform.pos.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.pos.application.internal.PosCardAdjustmentService;
import za.co.handyflow.platform.pos.application.internal.PosCardSaleService;
import za.co.handyflow.platform.pos.application.internal.PosCardSlipService;
import za.co.handyflow.platform.pos.application.internal.PosCardService;
import za.co.handyflow.platform.pos.application.internal.PosStoreCreditService;
import za.co.handyflow.platform.pos.dto.PosCardDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/**
 * Gift cards and store credit (G3). Looking a card up needs only POS_SELL; activating and cancelling need POS_CARD_ISSUE; the settings need POS_ADMIN.
 * There is no route that issues a card on its own: a card is made by a paid sale (/sell) or, later, a refund (G5), so no money-for-nothing route exists.
 */
@RestController
@RequestMapping("/api/v1/pos/cards")
@RequiredArgsConstructor
@Tag(name = "POS & Stock", description = "Point of sale, inventory management and purchase orders")
public class PosCardController {

    private final PosCardService service;
    private final PosCardSaleService saleService;
    private final PosStoreCreditService storeCreditService;
    private final PosCardAdjustmentService adjustmentService;
    private final PosCardSlipService slipService;

    @GetMapping("/settings")
    @PreAuthorize("hasAnyAuthority('POS_READ', 'POS_ADMIN')")
    @Operation(summary = "Gift card settings")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Change gift card settings. Turning cards on needs the lock numbers")
    public ResponseEntity<ApiResponse<Settings>> updateSettings(@RequestBody Settings req) {
        return ResponseEntity.ok(ApiResponse.success("Gift card settings saved",
                service.updateSettings(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/lookup")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Find a card by its code. Wrong codes count against the caller and lock lookups for a while")
    public ResponseEntity<ApiResponse<CardView>> lookup(@RequestBody LookupRequest req) {
        return ResponseEntity.ok(ApiResponse.success(
                service.lookup(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), req.code())));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('POS_CARD_ISSUE', 'POS_CARD_ADJUST', 'POS_MANAGE', 'POS_ADMIN')")
    @Operation(summary = "One card and its entries (never its code)")
    public ResponseEntity<ApiResponse<CardDetail>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAuthority('POS_CARD_ISSUE')")
    @Operation(summary = "Activate a card that has not been activated")
    public ResponseEntity<ApiResponse<CardView>> activate(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Card activated", service.activate(
                TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('POS_CARD_ISSUE')")
    @Operation(summary = "Cancel a card. Takes off what remains and needs a reason")
    public ResponseEntity<ApiResponse<CardView>> cancel(@PathVariable UUID id, @RequestBody CancelRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Card cancelled", service.cancel(
                TenantContext.getTenantIdAsObject(), id, req.reason(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/sell")
    @PreAuthorize("hasAuthority('POS_CARD_ISSUE')")
    @Operation(summary = "Sell a gift card for cash, card or EFT. Returns the code once. Not revenue; cash goes into the open drawer")
    public ResponseEntity<ApiResponse<Sold>> sell(@RequestBody SellRequest req,
            @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean manager = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "POS_MANAGE".equals(a.getAuthority()) || "POS_ADMIN".equals(a.getAuthority()));
        return ResponseEntity.status(201).body(ApiResponse.success("Gift card sold", saleService.sell(TenantContext.getTenantIdAsObject(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), tillId, manager, req)));
    }

    @GetMapping("/store-credit/waiting")
    @PreAuthorize("hasAuthority('POS_CARD_ISSUE')")
    @Operation(summary = "Refunds given as store credit that have no card yet (up to 100, oldest first). Shows no codes")
    public ResponseEntity<ApiResponse<java.util.List<CreditWaiting>>> creditsWaiting() {
        return ResponseEntity.ok(ApiResponse.success("OK", storeCreditService.waiting(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/store-credit/{refundId}")
    @PreAuthorize("hasAuthority('POS_CARD_ISSUE')")
    @Operation(summary = "Issue the store credit a STORE_CREDIT refund promised. Once per refund; the code is shown only the first time")
    public ResponseEntity<ApiResponse<StoreCredit>> storeCredit(@PathVariable UUID refundId) {
        return ResponseEntity.status(201).body(ApiResponse.success("Store credit issued", storeCreditService.issueForRefund(
                TenantContext.getTenantIdAsObject(), refundId, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/expire-due")
    @PreAuthorize("hasAuthority('POS_CARD_ISSUE')")
    @Operation(summary = "Expire every active card that has reached its expiry date. Runs only when asked")
    public ResponseEntity<ApiResponse<ExpiryResult>> expireDue() {
        return ResponseEntity.ok(ApiResponse.success("Expiry run done", service.runExpiry(
                TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/{id}/reissue")
    @PreAuthorize("hasAuthority('POS_CARD_ADJUST')")
    @Operation(summary = "Replace a lost card: cancel it and make a new one for the same balance and expiry. The new code is shown once")
    public ResponseEntity<ApiResponse<Issued>> reissue(@PathVariable UUID id, @RequestBody ReissueRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Card replaced", service.reissue(
                TenantContext.getTenantIdAsObject(), id, req.reason(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/liability")
    @PreAuthorize("hasAnyAuthority('POS_CARD_ISSUE', 'POS_CARD_ADJUST', 'POS_MANAGE', 'POS_ADMIN')")
    @Operation(summary = "What is owed on gift cards and store credit, what moved, and a proof the two agree")
    public ResponseEntity<ApiResponse<Liability>> liability() {
        return ResponseEntity.ok(ApiResponse.success(service.liability(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/{id}/adjustments")
    @PreAuthorize("hasAuthority('POS_CARD_ADJUST')")
    @Operation(summary = "Ask to change a card's balance by hand. Nothing moves until a different person approves it")
    public ResponseEntity<ApiResponse<AdjustmentView>> requestAdjustment(@PathVariable UUID id, @RequestBody AdjustRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Adjustment requested", adjustmentService.request(
                TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/adjustments")
    @PreAuthorize("hasAuthority('POS_CARD_ADJUST')")
    @Operation(summary = "Balance adjustments by status (default PENDING), newest first")
    public ResponseEntity<ApiResponse<java.util.List<AdjustmentView>>> adjustments(@RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(adjustmentService.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @PostMapping("/adjustments/{adjustmentId}/approve")
    @PreAuthorize("hasAuthority('POS_CARD_ADJUST')")
    @Operation(summary = "Approve a balance adjustment. Must be someone other than who asked")
    public ResponseEntity<ApiResponse<AdjustmentView>> approveAdjustment(@PathVariable UUID adjustmentId, @RequestBody(required = false) DecideRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Adjustment approved", adjustmentService.approve(
                TenantContext.getTenantIdAsObject(), adjustmentId, req == null ? null : req.note(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/adjustments/{adjustmentId}/reject")
    @PreAuthorize("hasAuthority('POS_CARD_ADJUST')")
    @Operation(summary = "Refuse a balance adjustment, with a reason. Must be someone other than who asked")
    public ResponseEntity<ApiResponse<AdjustmentView>> rejectAdjustment(@PathVariable UUID adjustmentId, @RequestBody DecideRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Adjustment refused", adjustmentService.reject(
                TenantContext.getTenantIdAsObject(), adjustmentId, req.note(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/{id}/slip")
    @PreAuthorize("hasAuthority('POS_CARD_ISSUE')")
    @Operation(summary = "The numbered till slip for a gift card sale. Each call counts as a print; the second and later say REPRINT. Never shows the code")
    public ResponseEntity<ApiResponse<SlipView>> slip(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(slipService.print(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
