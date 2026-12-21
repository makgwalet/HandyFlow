package za.co.handyflow.platform.complianceservices.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.application.internal.ComplianceDeadlineMaintenanceService;
import za.co.handyflow.platform.complianceservices.application.internal.StarterCatalogueService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/compliance-services")
@RequiredArgsConstructor
@Tag(name = "Compliance Services - Deadline engine", description = "Update every client's deadlines at once; add the South African starter obligations")
public class ComplianceDeadlineEngineController {

    private static final String MANAGE = "hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')";

    private final ComplianceDeadlineMaintenanceService maintenance;
    private final StarterCatalogueService starter;
    private final FeatureGuard featureGuard;

    /** The same work the nightly run does, for this practice only, on demand. */
    @PostMapping("/deadlines/refresh")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ComplianceDeadlineMaintenanceService.Result>> refresh() {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Deadlines updated for every active client",
                maintenance.runForTenant(TenantContext.getTenantIdAsObject(), LocalDate.now(BusinessTime.DEFAULT_ZONE))));
    }

    @PostMapping("/obligations/starter-set")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<StarterCatalogueService.Result>> addStarterSet() {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Starter obligations added as drafts",
                starter.install(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId())));
    }
}
