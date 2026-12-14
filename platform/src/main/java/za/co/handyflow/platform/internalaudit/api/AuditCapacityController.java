package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditCapacityService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditCapacityService.View;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/capacity")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Capacity planning", description = "Auditor days available, days budgeted per plan entry, and who is allocated")
public class AuditCapacityController {
    private final AuditCapacityService service;
    private final FeatureGuard featureGuard;

    public record AvailableRequest(BigDecimal availableDays, String note) {}
    public record BudgetRequest(BigDecimal budgetDays) {}
    public record AllocationRequest(BigDecimal days) {}

    private ResponseEntity<ApiResponse<View>> ok(View v) { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(v)); }

    @GetMapping("/{year}")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Capacity view for a plan year: each auditor's days available and allocated, each plan entry's budget and allocation, and the totals")
    public ResponseEntity<ApiResponse<View>> view(@PathVariable int year) { featureGuard.requireModule("internal-audit"); return ok(service.view(TenantContext.getTenantIdAsObject(), year)); }

    @GetMapping("/{year}/staffing")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "For each engagement raised from the year's plan: who was allocated days but is not assigned, and who is assigned but was not allocated. Read only.")
    public ResponseEntity<ApiResponse<AuditCapacityService.StaffingView>> staffing(@PathVariable int year) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.staffing(TenantContext.getTenantIdAsObject(), year)));
    }

    @PutMapping("/{year}/auditors/{userId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_PLAN_MANAGE')")
    @Operation(summary = "Set the days an auditor has available in the year (whole or half days, 0 to 366)")
    public ResponseEntity<ApiResponse<View>> setAvailable(@PathVariable int year, @PathVariable UUID userId, @RequestBody AvailableRequest req) {
        featureGuard.requireModule("internal-audit");
        return ok(service.setAvailable(TenantContext.getTenantIdAsObject(), year, userId, req.availableDays(), req.note(), TenantContext.getCurrentUserId()));
    }

    @PutMapping("/plan-entries/{entryId}/budget")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_PLAN_MANAGE')")
    @Operation(summary = "Set or clear (null) the days budgeted for a plan entry. Allowed on an approved plan: it does not change what the plan covers.")
    public ResponseEntity<ApiResponse<View>> setBudget(@PathVariable UUID entryId, @RequestBody BudgetRequest req) {
        featureGuard.requireModule("internal-audit");
        return ok(service.setBudget(TenantContext.getTenantIdAsObject(), entryId, req.budgetDays(), TenantContext.getCurrentUserId()));
    }

    @PutMapping("/plan-entries/{entryId}/allocations/{userId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_PLAN_MANAGE')")
    @Operation(summary = "Allocate days of an auditor to a plan entry; 0 or null removes the allocation")
    public ResponseEntity<ApiResponse<View>> setAllocation(@PathVariable UUID entryId, @PathVariable UUID userId, @RequestBody AllocationRequest req) {
        featureGuard.requireModule("internal-audit");
        return ok(service.setAllocation(TenantContext.getTenantIdAsObject(), entryId, userId, req.days(), TenantContext.getCurrentUserId()));
    }
}
