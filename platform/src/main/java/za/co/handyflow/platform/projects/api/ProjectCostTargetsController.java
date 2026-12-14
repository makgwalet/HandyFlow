package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.projects.ProjectCosting;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

/** The "charge to project" picker for other modules: live projects the person may see, with their budget lines (names only, no amounts). */
@RestController
@RequestMapping("/api/v1/projects/cost-targets")
@RequiredArgsConstructor
@Tag(name = "Project cost targets")
public class ProjectCostTargetsController {

    private final ProjectCosting costing;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PM_READ','AP_MANAGE','BILLING_MANAGE','EXPENSES_MANAGE','USER_CREATE','SCM_ORDER','FLEET_MANAGE','FLEET_FUEL_RECORD')")
    @Operation(summary = "Projects and budget lines a cost can be charged to")
    public ResponseEntity<ApiResponse<List<ProjectCosting.Target>>> targets() {
        return ResponseEntity.ok(ApiResponse.success("Success", costing.targets(TenantContext.getTenantIdAsObject())));
    }
}
