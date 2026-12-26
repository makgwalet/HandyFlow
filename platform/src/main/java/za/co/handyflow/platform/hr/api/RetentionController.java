package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.RetentionService;
import za.co.handyflow.platform.hr.dto.DataProtectionDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.UUID;

/**
 * How long a company keeps the identity details of people who have left. The period is set by payroll configuration admins; anonymising a
 * leaver whose period has run out is an HR manager's decision and needs access to sensitive records.
 */
@RestController("hrRetentionController")
@RequestMapping("/api/v1/hr/retention")
@RequiredArgsConstructor
@Tag(name = "HR retention", description = "Keeping and anonymising the details of people who have left")
public class RetentionController {

    private final RetentionService retention;

    @GetMapping
    @PreAuthorize("hasAuthority('HR_MANAGE') or T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "The retention period (none until a company sets one) and the leavers who are waiting or due")
    public ResponseEntity<ApiResponse<DataProtectionDtos.RetentionView>> view() {
        return ResponseEntity.ok(ApiResponse.success(retention.view(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)")
    @Operation(summary = "Set the retention period in years (at least 5), or send no years to switch it off. A reason is kept")
    public ResponseEntity<ApiResponse<DataProtectionDtos.RetentionView>> set(@RequestBody DataProtectionDtos.SetRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Retention saved", retention.set(TenantContext.getTenantIdAsObject(), req.years(), req.reason(), user(principal))));
    }

    @PostMapping("/employees/{id}/anonymise")
    @PreAuthorize("hasAuthority('HR_MANAGE') and hasAuthority('HR_SENSITIVE_READ')")
    @Operation(summary = "Anonymise one leaver whose retention period has run out. Payslips and tax certificates are not touched")
    public ResponseEntity<ApiResponse<DataProtectionDtos.RetentionView>> anonymise(@PathVariable UUID id, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Anonymised", retention.anonymise(TenantContext.getTenantIdAsObject(), id, user(principal))));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
