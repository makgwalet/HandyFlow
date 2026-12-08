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
import za.co.handyflow.platform.internalaudit.application.internal.RiskAcceptanceService;
import za.co.handyflow.platform.internalaudit.application.internal.RiskAcceptanceService.Acceptance;
import za.co.handyflow.platform.internalaudit.dto.RiskAcceptanceDtos.AcceptanceDecisionRequest;
import za.co.handyflow.platform.internalaudit.dto.RiskAcceptanceDtos.AcceptanceRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Risk acceptance", description = "Formally accepting a register risk, for a limited time, with an approver who is not the risk owner")
public class AuditRiskAcceptanceController {
    private final RiskAcceptanceService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/risks/{id}/acceptances")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Acceptance requests for a risk, newest first")
    public ResponseEntity<ApiResponse<List<Acceptance>>> forRisk(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.forRisk(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/risks/{id}/acceptances")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE')")
    @Operation(summary = "Ask to accept an open risk until a date (at most a year ahead). A different approver decides.")
    public ResponseEntity<ApiResponse<Acceptance>> request(@PathVariable UUID id, @Valid @RequestBody AcceptanceRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(service.request(TenantContext.getTenantIdAsObject(), id,
                req.reason(), req.acceptedUntil(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/risk-acceptances/pending")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Acceptance requests waiting for a decision, oldest first")
    public ResponseEntity<ApiResponse<List<Acceptance>>> pending() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.pending(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/risk-acceptances/{id}/approve")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_PLAN_APPROVE')")
    @Operation(summary = "Accept the risk. Not the person who asked or the risk owner (a reason of 10 to 500 characters lets a one-person team do it, recorded in the audit trail).")
    public ResponseEntity<ApiResponse<Acceptance>> approve(@PathVariable UUID id, @Valid @RequestBody(required = false) AcceptanceDecisionRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.approve(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.note(),
                TenantContext.getCurrentUserId())));
    }

    @PostMapping("/risk-acceptances/{id}/reject")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_PLAN_APPROVE')")
    public ResponseEntity<ApiResponse<Acceptance>> reject(@PathVariable UUID id, @Valid @RequestBody AcceptanceDecisionRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.reject(TenantContext.getTenantIdAsObject(), id, req.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/risk-acceptances/{id}/withdraw")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE')")
    public ResponseEntity<ApiResponse<Acceptance>> withdraw(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.withdraw(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
