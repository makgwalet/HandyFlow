package za.co.handyflow.platform.agriculture.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetService;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetService.Caller;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos.Detail;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos.Summary;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Season budgets and what actually happened. Seeing one needs AGRICULTURE_FINANCE and INVOICE_READ (the actuals include revenue, like the
 * Profitability screen); writing needs AGRICULTURE_BUDGET_MANAGE, and approval must be by a different person from the one who wrote the lines.
 * Which farms a person may use is decided by the farm-access guard from the URL. See docs/agriculture/AGRICULTURE-BUDGETS-2026-12-26.md.
 */
@RestController
@RequestMapping("/api/v1/agriculture")
@RequiredArgsConstructor
@Tag(name = "Agriculture - Budgets", description = "Season budgets compared with actual revenue and direct costs")
public class AgBudgetController {

    private final AgBudgetService service;
    private final FeatureGuard featureGuard;

    private static Caller caller() { return new Caller(TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()); }

    private TenantId tenant() {
        featureGuard.requireModule("agriculture");
        return TenantContext.getTenantIdAsObject();
    }

    private TenantId tenantWithRevenue() {
        TenantId t = tenant();
        featureGuard.requireModule("invoicing");   // the actuals include revenue, as on the Profitability screen
        return t;
    }

    @GetMapping("/farms/{farmId}/budgets")
    @PreAuthorize("hasAuthority('AGRICULTURE_FINANCE') and hasAuthority('INVOICE_READ')")
    @Operation(summary = "The budgets of a farm, newest revision first within each season")
    public ResponseEntity<ApiResponse<List<Summary>>> list(@PathVariable UUID farmId) {
        return ResponseEntity.ok(ApiResponse.success(service.list(tenantWithRevenue(), farmId)));
    }

    @GetMapping("/budgets/{id}")
    @PreAuthorize("hasAuthority('AGRICULTURE_FINANCE') and hasAuthority('INVOICE_READ')")
    @Operation(summary = "One budget with its lines and the actuals of its season, computed now")
    public ResponseEntity<ApiResponse<Detail>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.get(tenantWithRevenue(), id)));
    }

    @PostMapping("/farms/{farmId}/budgets")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAuthority('AGRICULTURE_BUDGET_MANAGE') and hasAuthority('AGRICULTURE_FINANCE') and hasAuthority('INVOICE_READ')")
    @Operation(summary = "Start a draft budget for a season of the farm")
    public ResponseEntity<ApiResponse<Detail>> create(@PathVariable UUID farmId, @Valid @RequestBody BudgetDtos.Create req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(service.create(tenantWithRevenue(), caller(), farmId, req)));
    }

    @PutMapping("/budgets/{id}/lines")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAuthority('AGRICULTURE_BUDGET_MANAGE') and hasAuthority('AGRICULTURE_FINANCE') and hasAuthority('INVOICE_READ')")
    @Operation(summary = "Write the lines of a draft budget (the lines sent replace the lines held)")
    public ResponseEntity<ApiResponse<Detail>> saveLines(@PathVariable UUID id, @Valid @RequestBody BudgetDtos.SaveLines req) {
        return ResponseEntity.ok(ApiResponse.success(service.saveLines(tenantWithRevenue(), caller(), id, req)));
    }

    @PostMapping("/budgets/{id}/approve")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAuthority('AGRICULTURE_BUDGET_MANAGE') and hasAuthority('AGRICULTURE_FINANCE') and hasAuthority('INVOICE_READ')")
    @Operation(summary = "Approve a draft budget (a different person from the one who wrote the lines); it then locks")
    public ResponseEntity<ApiResponse<Detail>> approve(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.approve(tenantWithRevenue(), caller(), id)));
    }

    @PostMapping("/budgets/{id}/revise")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAuthority('AGRICULTURE_BUDGET_MANAGE') and hasAuthority('AGRICULTURE_FINANCE') and hasAuthority('INVOICE_READ')")
    @Operation(summary = "Make a new draft from an approved budget; the approved one stays in force until the draft is approved")
    public ResponseEntity<ApiResponse<Detail>> revise(@PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(service.revise(tenantWithRevenue(), caller(), id)));
    }

    @DeleteMapping("/budgets/{id}")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAuthority('AGRICULTURE_BUDGET_MANAGE')")
    @Operation(summary = "Delete a draft budget (an approved one is never deleted)")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        service.delete(tenant(), id);
        return ResponseEntity.ok(ApiResponse.success("Budget deleted", null));
    }
}
