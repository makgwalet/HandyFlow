package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PayLeaveService;
import za.co.handyflow.platform.payrollbureau.dto.PayLeaveDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Leave for clients' employees, bureau side. */
@RestController
@RequestMapping("/api/v1/payroll-bureau")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau Leave", description = "Leave types, balances and requests")
public class PayLeaveController {

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";
    private static final String MANAGE_ANY = "hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    private final PayLeaveService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/leave/requests")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Every leave request across clients, newest first")
    public ResponseEntity<ApiResponse<List<LeaveRequest>>> requests() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.allRequests(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/clients/{clientId}/leave")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "A client's leave types, balances and requests")
    public ResponseEntity<ApiResponse<ClientLeave>> client(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.forClient(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping("/clients/{clientId}/leave/types")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Add or change a leave type for a client")
    public ResponseEntity<ApiResponse<LeaveType>> saveType(@PathVariable UUID clientId, @Valid @RequestBody TypeRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.saveType(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @PostMapping("/clients/{clientId}/leave/requests")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Enter a leave request for an employee")
    public ResponseEntity<ApiResponse<LeaveRequest>> create(@PathVariable UUID clientId, @Valid @RequestBody CreateRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.bureauRequest(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId(), req)));
    }

    @PostMapping("/leave/requests/{id}/approve")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Approve; a note is needed when it is more than the balance")
    public ResponseEntity<ApiResponse<LeaveRequest>> approve(@PathVariable UUID id, @Valid @RequestBody(required = false) NoteRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.approve(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req == null ? null : req.note())));
    }

    @PostMapping("/leave/requests/{id}/reject")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Reject, with a reason")
    public ResponseEntity<ApiResponse<LeaveRequest>> reject(@PathVariable UUID id, @Valid @RequestBody NoteRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.reject(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req.note())));
    }

    @PostMapping("/leave/requests/{id}/cancel")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Cancel a waiting or approved request, with a reason")
    public ResponseEntity<ApiResponse<LeaveRequest>> cancel(@PathVariable UUID id, @Valid @RequestBody NoteRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.cancel(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req.note())));
    }

    @PostMapping("/clients/{clientId}/leave/adjustments")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Add or take off days: opening balances and corrections")
    public ResponseEntity<ApiResponse<ClientLeave>> adjust(@PathVariable UUID clientId, @Valid @RequestBody AdjustRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.adjust(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId(), req)));
    }
}
