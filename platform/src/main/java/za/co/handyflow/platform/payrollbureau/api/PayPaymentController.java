package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PayPaymentService;
import za.co.handyflow.platform.payrollbureau.dto.PayPaymentDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/** Follows bank files to the bank and tracks payments the bank returned. */
@RestController
@RequestMapping("/api/v1/payroll-bureau")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau Payments", description = "Bank file sent and paid, returned payments")
public class PayPaymentController {

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";
    private static final String MANAGE_ANY = "hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    private final PayPaymentService paymentService;
    private final FeatureGuard featureGuard;

    @GetMapping("/payments")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Finalised runs and where their payment stands")
    public ResponseEntity<ApiResponse<Overview>> overview() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(paymentService.overview(TenantContext.getTenantIdAsObject(), LocalDate.now(ZoneId.of("Africa/Johannesburg")))));
    }

    @GetMapping("/pay-runs/{runId}/payments")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "A run's returned payments and the people who were paid")
    public ResponseEntity<ApiResponse<RunPayments>> forRun(@PathVariable UUID runId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(paymentService.forRun(TenantContext.getTenantIdAsObject(), runId)));
    }

    @PostMapping("/bank-files/{fileId}/sent")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Mark the bank file as sent to the bank; not by the person who made it, unless an administrator")
    public ResponseEntity<ApiResponse<Void>> sent(@PathVariable UUID fileId) {
        featureGuard.requireModule("payrollbureau");
        paymentService.markSent(TenantContext.getTenantIdAsObject(), fileId, TenantContext.getCurrentUserId(), PayPaymentService.currentUserIsAdmin());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping("/bank-files/{fileId}/paid")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Confirm the bank paid, with the bank's reference")
    public ResponseEntity<ApiResponse<Void>> paid(@PathVariable UUID fileId, @Valid @RequestBody PaidRequest req) {
        featureGuard.requireModule("payrollbureau");
        paymentService.markPaid(TenantContext.getTenantIdAsObject(), fileId, TenantContext.getCurrentUserId(), PayPaymentService.currentUserIsAdmin(), req.paidOn(), req.reference());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping("/bank-files/{fileId}/unsend")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Take back a send, with a reason; only before the bank has paid")
    public ResponseEntity<ApiResponse<Void>> unsend(@PathVariable UUID fileId, @Valid @RequestBody ReasonRequest req) {
        featureGuard.requireModule("payrollbureau");
        paymentService.unsend(TenantContext.getTenantIdAsObject(), fileId, req.reason());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping("/pay-runs/{runId}/payment-returns")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Record that the bank returned one employee's payment")
    public ResponseEntity<ApiResponse<Return>> recordReturn(@PathVariable UUID runId, @Valid @RequestBody ReturnRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(paymentService.recordReturn(TenantContext.getTenantIdAsObject(), runId, TenantContext.getCurrentUserId(), req)));
    }

    @PostMapping("/payment-returns/{id}/repaid")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Mark a returned payment as paid again")
    public ResponseEntity<ApiResponse<Return>> repaid(@PathVariable UUID id, @Valid @RequestBody RepaidRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(paymentService.repay(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req.repaidOn(), req.reference())));
    }
}
