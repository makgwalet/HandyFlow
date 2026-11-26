package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PayCorrectionService;
import za.co.handyflow.platform.payrollbureau.application.internal.PayPaymentService;
import za.co.handyflow.platform.payrollbureau.dto.PayCorrectionDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Arrears and overpayment recoveries. */
@RestController
@RequestMapping("/api/v1/payroll-bureau")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau Corrections", description = "Arrears and overpayment recovery")
public class PayCorrectionController {

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";
    private static final String MANAGE_ANY = "hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    private final PayCorrectionService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/corrections")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "All corrections, newest first, with their instalments")
    public ResponseEntity<ApiResponse<List<Correction>>> list() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/clients/{clientId}/corrections")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Raise a correction: arrears to pay, or an overpayment to recover, over one or more runs")
    public ResponseEntity<ApiResponse<Correction>> raise(@PathVariable UUID clientId, @Valid @RequestBody RaiseRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.raise(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId(), req)));
    }

    @PostMapping("/corrections/{id}/approve")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Approve; the client's reviewer or an administrator, never the person who raised it")
    public ResponseEntity<ApiResponse<Correction>> approve(@PathVariable UUID id, @Valid @RequestBody(required = false) ApproveRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.approve(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(),
                PayPaymentService.currentUserIsAdmin(), req == null ? null : req.note())));
    }

    @PostMapping("/corrections/{id}/reject")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Reject, with a reason")
    public ResponseEntity<ApiResponse<Correction>> reject(@PathVariable UUID id, @Valid @RequestBody NoteRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.reject(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(),
                PayPaymentService.currentUserIsAdmin(), req.note())));
    }

    @PostMapping("/corrections/{id}/cancel")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Cancel what is left of a correction, with a reason")
    public ResponseEntity<ApiResponse<Correction>> cancel(@PathVariable UUID id, @Valid @RequestBody NoteRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.cancel(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req.note())));
    }

    @GetMapping("/corrections/{id}/runs")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Draft runs this correction could be applied to")
    public ResponseEntity<ApiResponse<List<CandidateRun>>> runs(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.candidateRuns(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/correction-instalments/{id}/apply")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Put an instalment on a draft pay run as a pay item")
    public ResponseEntity<ApiResponse<Correction>> apply(@PathVariable UUID id, @Valid @RequestBody ApplyRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.apply(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req.runId())));
    }

    @PostMapping("/correction-instalments/{id}/unapply")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Take an instalment off its run, while the run is still a draft or if it was reversed")
    public ResponseEntity<ApiResponse<Correction>> unapply(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.unapply(TenantContext.getTenantIdAsObject(), id)));
    }
}
