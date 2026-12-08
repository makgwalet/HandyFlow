package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.RiskOverrideRequestService;
import za.co.handyflow.platform.internalaudit.application.internal.RiskOverrideRequestService.OverrideRequest;
import za.co.handyflow.platform.internalaudit.dto.RiskOverrideDtos.OverrideChangeRequest;
import za.co.handyflow.platform.internalaudit.dto.RiskOverrideDtos.OverrideDecisionRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Risk override requests", description = "Asking to change an area's risk level after its plan is approved, and accepting or rejecting it")
public class AuditRiskOverrideController {
    private final RiskOverrideRequestService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/risk-assessments/{id}/override-requests")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Change requests for an assessment, newest first")
    public ResponseEntity<ApiResponse<List<OverrideRequest>>> forAssessment(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.forAssessment(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/risk-assessments/{id}/override-requests")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_OVERRIDE')")
    @Operation(summary = "Ask to change an assessment's final risk. One request at a time; a different approver accepts it.")
    public ResponseEntity<ApiResponse<OverrideRequest>> request(@PathVariable UUID id, @Valid @RequestBody OverrideChangeRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(service.request(TenantContext.getTenantIdAsObject(), id,
                req.requestedRisk(), req.reason(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/risk-override-requests/pending")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Change requests waiting for a decision, oldest first")
    public ResponseEntity<ApiResponse<List<OverrideRequest>>> pending() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.pending(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/risk-override-requests/{id}/approve")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_PLAN_APPROVE')")
    @Operation(summary = "Accept a change. Not the person who asked (a reason of 10 to 500 characters lets a one-person team do it, recorded in the audit trail).")
    public ResponseEntity<ApiResponse<OverrideRequest>> approve(@PathVariable UUID id, @Valid @RequestBody(required = false) OverrideDecisionRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.approve(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.note(),
                TenantContext.getCurrentUserId())));
    }

    @PostMapping("/risk-override-requests/{id}/reject")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_PLAN_APPROVE')")
    public ResponseEntity<ApiResponse<OverrideRequest>> reject(@PathVariable UUID id, @Valid @RequestBody OverrideDecisionRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.reject(TenantContext.getTenantIdAsObject(), id, req.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/risk-override-requests/{id}/withdraw")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_OVERRIDE')")
    public ResponseEntity<ApiResponse<OverrideRequest>> withdraw(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.withdraw(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
