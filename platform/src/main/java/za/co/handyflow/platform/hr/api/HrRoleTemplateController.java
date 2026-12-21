package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.hr.application.internal.HrRoleTemplateService;
import za.co.handyflow.platform.hr.dto.HrRoleTemplateResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@RestController
@RequestMapping("/api/v1/hr/role-templates")
@RequiredArgsConstructor
@Tag(name = "HR role templates", description = "Starting roles for HR and payroll, added to a company only when someone chooses")
public class HrRoleTemplateController {

    private final HrRoleTemplateService service;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('HR_MANAGE','ROLE_MANAGE')")
    @Operation(summary = "The HR and payroll starting roles, and which this company already has")
    public ResponseEntity<ApiResponse<HrRoleTemplateResponse>> list() {
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/{key}/add")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    @Operation(summary = "Add a starting role to this company. Nobody is given it; assign it on the Roles screen")
    public ResponseEntity<ApiResponse<HrRoleTemplateResponse.Added>> add(@PathVariable String key) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Role added",
                service.add(TenantContext.getTenantIdAsObject(), key)));
    }
}
