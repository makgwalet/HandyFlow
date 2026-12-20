package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.DepositService;
import za.co.handyflow.platform.property.application.internal.NoticeService;
import za.co.handyflow.platform.property.dto.DepositDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Deposit register and statutory notices (PR-3). Reads need PROPERTY_READ, changes PROPERTY_MANAGE, interest rates PROPERTY_ADMIN. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property deposits and notices", description = "Deposit register, interest, settlement, CPA notices")
public class PropertyDepositController {

    private final DepositService deposits;
    private final NoticeService notices;
    private final za.co.handyflow.platform.property.application.internal.PropertyGovernanceService governance;
    private final FeatureGuard featureGuard;

    private TenantId tenant() { return TenantContext.getTenantIdAsObject(); }

    private UUID user() {
        try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; }
    }

    @GetMapping("/deposits")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "Every lease with a deposit: held, interest, refund deadline, overdue refunds first")
    public ResponseEntity<ApiResponse<List<RegisterRow>>> register() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(deposits.register(tenant())));
    }

    @GetMapping("/leases/{id}/deposit")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "The deposit statement: money held, interest month by month, deductions, refund")
    public ResponseEntity<ApiResponse<DepositStatement>> statement(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(deposits.statement(tenant(), id, LocalDate.now())));
    }

    @PostMapping("/leases/{id}/deposit/deductions")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Propose a deduction. A reason and the evidence are required")
    public ResponseEntity<ApiResponse<DeductionResponse>> addDeduction(@PathVariable UUID id, @Valid @RequestBody DeductionRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Deduction added", deposits.addDeduction(tenant(), id, r, user())));
    }

    @DeleteMapping("/leases/{id}/deposit/deductions/{deductionId}")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Void>> removeDeduction(@PathVariable UUID id, @PathVariable UUID deductionId) {
        featureGuard.requireModule("property");
        deposits.removeDeduction(tenant(), id, deductionId);
        return ResponseEntity.ok(ApiResponse.success("Removed", null));
    }

    @PostMapping("/leases/{id}/deposit/settle")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Settle the deposit: add interest, apply the deductions, refund the rest")
    public ResponseEntity<ApiResponse<?>> settle(@PathVariable UUID id, @Valid @RequestBody SettleRequest r) {
        featureGuard.requireModule("property");
        UUID approval = governance.gateRefund(tenant(), id, r, user());
        if (approval != null) return ResponseEntity.accepted().body(ApiResponse.success("Sent for approval: a second person must approve before it is done", approval));
        return ResponseEntity.ok(ApiResponse.success("Deposit settled", deposits.settle(tenant(), id, r, user())));
    }

    @GetMapping("/deposits/rates")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<RateResponse>>> rates() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(deposits.rates(tenant())));
    }

    @PostMapping("/deposits/rates")
    @PreAuthorize("hasAuthority('PROPERTY_ADMIN')")
    @Operation(summary = "Add the annual interest rate the deposit account pays, from a date")
    public ResponseEntity<ApiResponse<RateResponse>> addRate(@Valid @RequestBody RateRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Rate saved", deposits.addRate(tenant(), r)));
    }

    // ── Notices ─────────────────────────────────────────────────────────────

    @GetMapping("/leases/{id}/cpa")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "The CPA expiry-notice window and where this lease stands")
    public ResponseEntity<ApiResponse<CpaStatus>> cpa(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(notices.status(tenant(), id)));
    }

    @GetMapping("/leases/{id}/notices")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<NoticeResponse>>> list(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(notices.notices(tenant(), id)));
    }

    @PostMapping("/leases/{id}/notices/expiry")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    @Operation(summary = "Record the one CPA expiry notice for this term (a warning is returned when it is outside the window)")
    public ResponseEntity<ApiResponse<NoticeResponse>> expiry(@PathVariable UUID id, @Valid @RequestBody GiveNoticeRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Notice recorded", notices.giveExpiryNotice(tenant(), id, r, user())));
    }

    @PostMapping("/leases/{id}/notices/cancellation")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    @Operation(summary = "Record a tenant's 20-business-day cancellation notice and its end date")
    public ResponseEntity<ApiResponse<NoticeResponse>> cancellation(@PathVariable UUID id, @Valid @RequestBody GiveNoticeRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Notice recorded", notices.giveTenantCancellation(tenant(), id, r, user())));
    }

    @PostMapping("/leases/{id}/notices/breach")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    @Operation(summary = "Give a breach notice; the tenant has 20 business days to remedy")
    public ResponseEntity<ApiResponse<NoticeResponse>> breach(@PathVariable UUID id, @Valid @RequestBody GiveNoticeRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Notice recorded", notices.giveBreachNotice(tenant(), id, r, user())));
    }

    @PostMapping("/leases/{id}/notices/{noticeId}/cancel-for-breach")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    @Operation(summary = "End the lease for breach once the remedy period has passed")
    public ResponseEntity<ApiResponse<Void>> cancelForBreach(@PathVariable UUID id, @PathVariable UUID noticeId) {
        featureGuard.requireModule("property");
        notices.cancelForBreach(tenant(), id, noticeId);
        return ResponseEntity.ok(ApiResponse.success("Lease cancelled", null));
    }
}
