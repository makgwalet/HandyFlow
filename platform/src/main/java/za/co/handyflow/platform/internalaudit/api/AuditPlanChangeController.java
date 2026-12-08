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
import za.co.handyflow.platform.internalaudit.application.internal.AuditPlanVersions;
import za.co.handyflow.platform.internalaudit.application.internal.PlanChangeRequestService;
import za.co.handyflow.platform.internalaudit.application.internal.PlanChangeRequestService.PlanChange;
import za.co.handyflow.platform.internalaudit.dto.PlanChangeRequestDtos.PlanChangeDecisionRequest;
import za.co.handyflow.platform.internalaudit.dto.PlanChangeRequestDtos.PlanChangeRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Plan versions and change requests", description = "Versions of an annual plan, and asking to change an approved plan")
public class AuditPlanChangeController {
    private final PlanChangeRequestService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/plans/{id}/versions")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Versions of a plan, newest first: version 1 is the plan as approved, each later one follows an approved change")
    public ResponseEntity<ApiResponse<List<AuditPlanVersions.Version>>> versions(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.versions(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/plans/{id}/change-requests")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Change requests for a plan, newest first")
    public ResponseEntity<ApiResponse<List<PlanChange>>> forPlan(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.forPlan(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/plans/{id}/change-requests")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_PLAN_MANAGE')")
    @Operation(summary = "Ask to add or change an entry of an approved plan. A different approver accepts it.")
    public ResponseEntity<ApiResponse<PlanChange>> request(@PathVariable UUID id, @Valid @RequestBody PlanChangeRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                service.request(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/plan-change-requests/pending")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Plan change requests waiting for a decision, oldest first")
    public ResponseEntity<ApiResponse<List<PlanChange>>> pending() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.pending(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/plan-change-requests/{id}/approve")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_PLAN_APPROVE')")
    @Operation(summary = "Accept a change and apply it. Not the person who asked (a reason lets a one-person team do it, recorded in the audit trail).")
    public ResponseEntity<ApiResponse<PlanChange>> approve(@PathVariable UUID id, @Valid @RequestBody(required = false) PlanChangeDecisionRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.approve(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.note(),
                TenantContext.getCurrentUserId())));
    }

    @PostMapping("/plan-change-requests/{id}/reject")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_PLAN_APPROVE')")
    public ResponseEntity<ApiResponse<PlanChange>> reject(@PathVariable UUID id, @Valid @RequestBody PlanChangeDecisionRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.reject(TenantContext.getTenantIdAsObject(), id, req.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/plan-change-requests/{id}/withdraw")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_PLAN_MANAGE')")
    public ResponseEntity<ApiResponse<PlanChange>> withdraw(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.withdraw(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
