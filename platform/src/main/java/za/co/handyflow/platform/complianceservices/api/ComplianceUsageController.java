package za.co.handyflow.platform.complianceservices.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.application.internal.CsUsageService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;

/** How much of the module the practice uses. Counts only; no client details. Measures; limits nothing. */
@RestController
@RequestMapping("/api/v1/compliance-services/usage")
@RequiredArgsConstructor
@Tag(name = "Compliance Services - usage")
public class ComplianceUsageController {

    private final CsUsageService usage;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<CsUsageService.Report>> report(@RequestParam(defaultValue = "12") int months) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(usage.report(TenantContext.getTenantIdAsObject(), months, LocalDate.now(BusinessTime.DEFAULT_ZONE))));
    }
}
