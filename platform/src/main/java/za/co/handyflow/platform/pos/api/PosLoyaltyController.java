package za.co.handyflow.platform.pos.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.pos.application.internal.PosLoyaltyService;
import za.co.handyflow.platform.pos.dto.PosLoyaltyDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** The loyalty programme (L1): switch, enrolment with recorded consent, withdrawal. Points come in L2. */
@RestController
@RequestMapping("/api/v1/pos/loyalty")
@RequiredArgsConstructor
@Tag(name = "POS & Stock", description = "Point of sale, inventory management and purchase orders")
public class PosLoyaltyController {

    private final PosLoyaltyService service;

    @GetMapping("/settings")
    @PreAuthorize("hasAnyAuthority('POS_READ', 'POS_ADMIN', 'POS_LOYALTY_ADMIN')")
    @Operation(summary = "Is the loyalty programme on")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('POS_LOYALTY_ADMIN')")
    @Operation(summary = "Turn the loyalty programme on or off")
    public ResponseEntity<ApiResponse<Settings>> updateSettings(@RequestBody Settings req) {
        return ResponseEntity.ok(ApiResponse.success("Loyalty settings saved",
                service.updateSettings(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/members")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Enrol a customer. Needs their recorded consent in CRM (purpose LOYALTY)")
    public ResponseEntity<ApiResponse<MemberView>> enrol(@RequestBody EnrolRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Customer enrolled",
                service.enrol(TenantContext.getTenantIdAsObject(), req.customerId(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/members")
    @PreAuthorize("hasAnyAuthority('POS_LOYALTY_ADMIN', 'POS_MANAGE', 'POS_ADMIN')")
    @Operation(summary = "The 200 most recently enrolled members")
    public ResponseEntity<ApiResponse<List<MemberView>>> members() {
        return ResponseEntity.ok(ApiResponse.success(service.recent(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/members/{customerId}")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "One member")
    public ResponseEntity<ApiResponse<MemberView>> member(@PathVariable UUID customerId) {
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject(), customerId)));
    }

    @PostMapping("/members/{customerId}/withdraw")
    @PreAuthorize("hasAuthority('POS_LOYALTY_ADMIN')")
    @Operation(summary = "Withdraw a member. History is kept; a reason is needed")
    public ResponseEntity<ApiResponse<MemberView>> withdraw(@PathVariable UUID customerId, @RequestBody WithdrawRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Member withdrawn", service.withdraw(
                TenantContext.getTenantIdAsObject(), customerId, req.reason(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/members/{customerId}/points")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "A member's latest points entries")
    public ResponseEntity<ApiResponse<List<PointsEntryView>>> points(@PathVariable UUID customerId) {
        return ResponseEntity.ok(ApiResponse.success(service.pointsFor(TenantContext.getTenantIdAsObject(), customerId)));
    }

    @PostMapping("/earn/{saleId}")
    @PreAuthorize("hasAuthority('POS_LOYALTY_ADMIN')")
    @Operation(summary = "Earn points for one sale now (catch-up). Once per sale; says why when none are given")
    public ResponseEntity<ApiResponse<EarnResult>> earn(@PathVariable UUID saleId) {
        return ResponseEntity.ok(ApiResponse.success(service.earnForSale(TenantContext.getTenantIdAsObject(), saleId,
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/reverse/refund/{refundId}")
    @PreAuthorize("hasAuthority('POS_LOYALTY_ADMIN')")
    @Operation(summary = "Take back points for one refund now (catch-up). Once per refund; says why when none are taken")
    public ResponseEntity<ApiResponse<ReverseResult>> reverseRefund(@PathVariable UUID refundId) {
        return ResponseEntity.ok(ApiResponse.success(service.reverseForRefund(TenantContext.getTenantIdAsObject(), refundId,
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/reverse/void/{saleId}")
    @PreAuthorize("hasAuthority('POS_LOYALTY_ADMIN')")
    @Operation(summary = "Take back all points for a voided sale now (catch-up). Once per sale")
    public ResponseEntity<ApiResponse<ReverseResult>> reverseVoid(@PathVariable UUID saleId) {
        return ResponseEntity.ok(ApiResponse.success(service.reverseForVoid(TenantContext.getTenantIdAsObject(), saleId,
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/report")
    @PreAuthorize("hasAnyAuthority('POS_LOYALTY_ADMIN', 'POS_MANAGE', 'POS_ADMIN')")
    @Operation(summary = "Loyalty points report for the last N days (default 30): members, points outstanding, earned, taken back, and a balance drift check. Points only, no cash value")
    public ResponseEntity<ApiResponse<Report>> report(@RequestParam(required = false) Integer days) {
        return ResponseEntity.ok(ApiResponse.success(service.report(TenantContext.getTenantIdAsObject(), days)));
    }
}
