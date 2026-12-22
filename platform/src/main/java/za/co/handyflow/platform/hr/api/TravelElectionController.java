package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.TravelElectionService;
import za.co.handyflow.platform.hr.dto.TravelElectionDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.UUID;

/** An employee's own taxable share of their travel allowance. Reading is for people who may read payroll; changing it is for payroll configurers. */
@RestController
@RequestMapping("/api/v1/hr/travel-election")
@RequiredArgsConstructor
@Tag(name = "Travel allowance election", description = "A taxable share of the travel allowance for one employee, where it differs from the tax year's")
public class TravelElectionController {

    private final TravelElectionService elections;

    @GetMapping
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "The people who have their own taxable share of the travel allowance")
    public ResponseEntity<ApiResponse<TravelElectionDtos.View>> view() {
        return ResponseEntity.ok(ApiResponse.success(elections.view(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/employees/{employeeId}")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)")
    @Operation(summary = "Set one employee's taxable share of the travel allowance in percent (blank removes it and the tax year's share applies)")
    public ResponseEntity<ApiResponse<TravelElectionDtos.View>> set(@PathVariable UUID employeeId, @RequestBody TravelElectionDtos.SetRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Travel allowance share saved", elections.set(TenantContext.getTenantIdAsObject(), employeeId,
                req.taxablePercent(), req.reason(), user(principal))));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
