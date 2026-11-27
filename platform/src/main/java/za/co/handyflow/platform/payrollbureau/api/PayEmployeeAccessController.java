package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PayEmployeeAccessService;
import za.co.handyflow.platform.payrollbureau.dto.PayEmployeeAccessDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Bureau staff control of employee self-service: invite, switch off, and release tax certificate copies. */
@RestController
@RequestMapping("/api/v1/payroll-bureau/clients/{clientId}/self-service")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau Employee Access", description = "Invite employees to self-service and switch it off")
public class PayEmployeeAccessController {

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";
    private static final String MANAGE_ANY = "hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    private final PayEmployeeAccessService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Each active employee and their self-service status")
    public ResponseEntity<ApiResponse<List<AccessRow>>> list(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.forClient(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/employees/{employeeId}/invite")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Email the employee an invite; a waiting invite is replaced")
    public ResponseEntity<ApiResponse<AccessRow>> invite(@PathVariable UUID clientId, @PathVariable UUID employeeId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.invite(TenantContext.getTenantIdAsObject(), clientId, employeeId, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/access/{accessId}/revoke")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Switch an employee's access off")
    public ResponseEntity<ApiResponse<Void>> revoke(@PathVariable UUID clientId, @PathVariable UUID accessId) {
        featureGuard.requireModule("payrollbureau");
        service.revoke(TenantContext.getTenantIdAsObject(), accessId, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/releases")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Tax certificate periods employees can see")
    public ResponseEntity<ApiResponse<List<Release>>> releases(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.releases(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/releases")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Make a period's tax certificate copies visible to employees")
    public ResponseEntity<ApiResponse<Release>> release(@PathVariable UUID clientId, @Valid @RequestBody ReleaseRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.release(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId(), req)));
    }

    @DeleteMapping("/releases")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Stop showing a period's tax certificate copies to employees")
    public ResponseEntity<ApiResponse<Void>> unrelease(@PathVariable UUID clientId, @RequestParam String period, @RequestParam int taxYear) {
        featureGuard.requireModule("payrollbureau");
        service.unrelease(TenantContext.getTenantIdAsObject(), clientId, period, taxYear);
        return ResponseEntity.ok(ApiResponse.success(null));
    }
}
