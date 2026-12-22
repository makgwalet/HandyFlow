package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.LeaveEntitlementService;
import za.co.handyflow.platform.hr.dto.LeaveEntitlementDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.UUID;

/** Leave entitlement figures for the company and for single employees. Changing them is for HR managers; each change is kept with a reason. */
@RestController
@RequestMapping("/api/v1/hr/leave-entitlements")
@RequiredArgsConstructor
@Tag(name = "Leave entitlements", description = "Annual, sick and family leave days beyond the standard, and counting leave days by work schedule")
public class LeaveEntitlementController {

    private final LeaveEntitlementService entitlements;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('HR_MANAGE','HR_READ')")
    @Operation(summary = "The company's leave entitlement figures and the people who have their own")
    public ResponseEntity<ApiResponse<LeaveEntitlementDtos.View>> view() {
        return ResponseEntity.ok(ApiResponse.success(entitlements.view(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/company")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Set the company's leave days (blank = standard) and whether leave days follow each person's work schedule")
    public ResponseEntity<ApiResponse<LeaveEntitlementDtos.View>> setCompany(@RequestBody LeaveEntitlementDtos.SetRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Leave entitlement saved", entitlements.setCompany(TenantContext.getTenantIdAsObject(),
                req.annualDays(), req.sickDays(), req.familyDays(), req.countBySchedule(), req.reason(), user(principal))));
    }

    @PutMapping("/employees/{employeeId}")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Set one employee's own leave days (all blank removes them and goes back to the company's figures)")
    public ResponseEntity<ApiResponse<LeaveEntitlementDtos.View>> setEmployee(@PathVariable UUID employeeId, @RequestBody LeaveEntitlementDtos.SetRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Leave entitlement saved", entitlements.setEmployee(TenantContext.getTenantIdAsObject(), employeeId,
                req.annualDays(), req.sickDays(), req.familyDays(), req.reason(), user(principal))));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
