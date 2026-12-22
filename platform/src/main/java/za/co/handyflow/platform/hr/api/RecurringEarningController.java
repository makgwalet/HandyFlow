package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.RecurringEarningService;
import za.co.handyflow.platform.hr.domain.model.RecurringEarningRules;
import za.co.handyflow.platform.hr.dto.RecurringEarningDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/** Recurring taxable earnings (regular allowances). Reading is for payroll reviewers; entering and changing is for payroll preparers. */
@RestController
@RequestMapping("/api/v1/hr")
@RequiredArgsConstructor
@Tag(name = "Recurring earnings", description = "Regular taxable allowances paid with every pay")
public class RecurringEarningController {

    private static final String READ = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)";
    private static final String WRITE = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)";

    private final RecurringEarningService service;

    @GetMapping("/recurring-earnings")
    @PreAuthorize(READ)
    @Operation(summary = "Recurring allowances, newest first. Filter by employee or by status ACTIVE, PAUSED or CANCELLED")
    public ResponseEntity<ApiResponse<List<RecurringEarningDtos.View>>> list(@RequestParam(required = false) UUID employeeId, @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), employeeId, status)));
    }

    @GetMapping("/recurring-earnings/{id}")
    @PreAuthorize(READ)
    @Operation(summary = "One allowance with its history")
    public ResponseEntity<ApiResponse<RecurringEarningDtos.Detail>> detail(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.detail(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/employees/{employeeId}/recurring-earnings")
    @PreAuthorize(WRITE)
    @Operation(summary = "Enter a recurring taxable allowance. It must name what it rests on")
    public ResponseEntity<ApiResponse<RecurringEarningDtos.View>> add(@PathVariable UUID employeeId, @RequestBody RecurringEarningDtos.AddRequest req, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Allowance entered", service.add(TenantContext.getTenantIdAsObject(), employeeId, req, user(principal))));
    }

    @PostMapping("/recurring-earnings/{id}/pause")
    @PreAuthorize(WRITE)
    @Operation(summary = "Pause an allowance, with the reason")
    public ResponseEntity<ApiResponse<RecurringEarningDtos.View>> pause(@PathVariable UUID id, @RequestBody RecurringEarningDtos.ChangeRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Paused", service.setStatus(TenantContext.getTenantIdAsObject(), id, RecurringEarningRules.PAUSED, req.reason(), user(principal))));
    }

    @PostMapping("/recurring-earnings/{id}/resume")
    @PreAuthorize(WRITE)
    @Operation(summary = "Resume a paused allowance, with the reason")
    public ResponseEntity<ApiResponse<RecurringEarningDtos.View>> resume(@PathVariable UUID id, @RequestBody RecurringEarningDtos.ChangeRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Resumed", service.setStatus(TenantContext.getTenantIdAsObject(), id, RecurringEarningRules.ACTIVE, req.reason(), user(principal))));
    }

    @PostMapping("/recurring-earnings/{id}/cancel")
    @PreAuthorize(WRITE)
    @Operation(summary = "Cancel an allowance for good, with the reason. Past payslips are not touched")
    public ResponseEntity<ApiResponse<RecurringEarningDtos.View>> cancel(@PathVariable UUID id, @RequestBody RecurringEarningDtos.ChangeRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Cancelled", service.setStatus(TenantContext.getTenantIdAsObject(), id, RecurringEarningRules.CANCELLED, req.reason(), user(principal))));
    }

    @PostMapping("/recurring-earnings/{id}/amount")
    @PreAuthorize(WRITE)
    @Operation(summary = "Change the amount paid each month, with the reason")
    public ResponseEntity<ApiResponse<RecurringEarningDtos.View>> amount(@PathVariable UUID id, @RequestBody RecurringEarningDtos.AmountRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Changed", service.changeAmount(TenantContext.getTenantIdAsObject(), id, req, user(principal))));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
