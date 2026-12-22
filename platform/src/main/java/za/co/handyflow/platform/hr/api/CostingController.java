package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.CostingService;
import za.co.handyflow.platform.hr.dto.CostingDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.UUID;

/** Cost centres and pay groups. Reading is for people who may read payroll; setting them up and moving people is for payroll configurers. */
@RestController
@RequestMapping("/api/v1/hr/costing")
@RequiredArgsConstructor
@Tag(name = "Cost centres and pay groups", description = "Where each person's pay is costed, and which people a pay run covers")
public class CostingController {

    private static final String READ = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)";
    private static final String CONFIGURE = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)";

    private final CostingService costing;

    @GetMapping
    @PreAuthorize(READ)
    @Operation(summary = "Cost centres, pay groups and the people who have one")
    public ResponseEntity<ApiResponse<CostingDtos.View>> view() {
        return ResponseEntity.ok(ApiResponse.success(costing.view(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/cost-centres")
    @PreAuthorize(CONFIGURE)
    @Operation(summary = "Add a cost centre")
    public ResponseEntity<ApiResponse<CostingDtos.View>> addCostCentre(@RequestBody CostingDtos.AddCostCentre req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Cost centre added", costing.addCostCentre(TenantContext.getTenantIdAsObject(), req, user(principal))));
    }

    @PutMapping("/cost-centres/{id}/active")
    @PreAuthorize(CONFIGURE)
    @Operation(summary = "Switch a cost centre on or off (it is never deleted)")
    public ResponseEntity<ApiResponse<CostingDtos.View>> costCentreActive(@PathVariable UUID id, @RequestBody CostingDtos.SetActive req) {
        return ResponseEntity.ok(ApiResponse.success("Saved", costing.setCostCentreActive(TenantContext.getTenantIdAsObject(), id, req.active())));
    }

    @PostMapping("/pay-groups")
    @PreAuthorize(CONFIGURE)
    @Operation(summary = "Add a pay group")
    public ResponseEntity<ApiResponse<CostingDtos.View>> addPayGroup(@RequestBody CostingDtos.AddPayGroup req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Pay group added", costing.addPayGroup(TenantContext.getTenantIdAsObject(), req, user(principal))));
    }

    @PutMapping("/pay-groups/{id}/active")
    @PreAuthorize(CONFIGURE)
    @Operation(summary = "Switch a pay group on or off (it is never deleted)")
    public ResponseEntity<ApiResponse<CostingDtos.View>> payGroupActive(@PathVariable UUID id, @RequestBody CostingDtos.SetActive req) {
        return ResponseEntity.ok(ApiResponse.success("Saved", costing.setPayGroupActive(TenantContext.getTenantIdAsObject(), id, req.active())));
    }

    @PutMapping("/employees/{employeeId}")
    @PreAuthorize(CONFIGURE)
    @Operation(summary = "Set one employee's cost centre and pay group (blank clears it), with a reason")
    public ResponseEntity<ApiResponse<CostingDtos.View>> assign(@PathVariable UUID employeeId, @RequestBody CostingDtos.Assign req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Saved", costing.assign(TenantContext.getTenantIdAsObject(), employeeId, req, user(principal))));
    }

    @GetMapping("/pay-runs/{payRunId}/report")
    @PreAuthorize(READ)
    @Operation(summary = "What a pay run cost, per cost centre")
    public ResponseEntity<ApiResponse<CostingDtos.Report>> report(@PathVariable UUID payRunId) {
        return ResponseEntity.ok(ApiResponse.success(costing.report(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
