package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.LeavePayRuleService;
import za.co.handyflow.platform.hr.dto.LeavePayRuleDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/** What a company pays during maternity, paternity, study and parental leave. Setting a rule is for payroll configuration admins. */
@RestController
@RequestMapping("/api/v1/hr/leave-pay-rules")
@RequiredArgsConstructor
@Tag(name = "Leave pay rules", description = "Pay during maternity, paternity, study and parental leave")
public class LeavePayRuleController {

    private final LeavePayRuleService rules;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('HR_MANAGE','HR_READ') or T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "The pay rule for each leave type that has one. Full pay until a company chooses")
    public ResponseEntity<ApiResponse<List<LeavePayRuleDtos.Row>>> list() {
        return ResponseEntity.ok(ApiResponse.success(rules.view(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/{leaveType}")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)")
    @Operation(summary = "Set the pay rule for a leave type. Applies to pay runs calculated afterwards; a reason is kept")
    public ResponseEntity<ApiResponse<List<LeavePayRuleDtos.Row>>> set(@PathVariable String leaveType, @RequestBody LeavePayRuleDtos.SetRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Leave pay rule saved", rules.set(TenantContext.getTenantIdAsObject(), leaveType,
                req.mode(), req.percent(), req.reason(), user(principal))));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
