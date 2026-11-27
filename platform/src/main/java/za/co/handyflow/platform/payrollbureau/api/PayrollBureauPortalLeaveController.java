package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.payrollbureau.application.internal.PayLeaveService;
import za.co.handyflow.platform.payrollbureau.dto.PayLeaveDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.UUID;

/** Client side of leave, for portal users with access to the client. */
@RestController
@RequestMapping("/api/v1/payroll-bureau/portal/clients/{clientId}/leave")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PORTAL_USER')")
@Tag(name = "Payroll Bureau Client Portal Leave", description = "Employees' leave balances and requests")
public class PayrollBureauPortalLeaveController {

    private final PayLeaveService service;

    @GetMapping
    @Operation(summary = "The client's leave types, balances and requests")
    public ResponseEntity<ApiResponse<ClientLeave>> mine(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(service.mine(portalUserId(), clientId)));
    }

    @PostMapping("/requests")
    @Operation(summary = "Ask for leave for an employee")
    public ResponseEntity<ApiResponse<LeaveRequest>> create(@PathVariable UUID clientId, @Valid @RequestBody CreateRequest req) {
        return ResponseEntity.ok(ApiResponse.success(service.portalRequest(portalUserId(), clientId, req)));
    }

    @PostMapping("/requests/{id}/withdraw")
    @Operation(summary = "Withdraw a request that has not been decided")
    public ResponseEntity<ApiResponse<LeaveRequest>> withdraw(@PathVariable UUID clientId, @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.portalWithdraw(portalUserId(), clientId, id)));
    }

    private UUID portalUserId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
    }
}
