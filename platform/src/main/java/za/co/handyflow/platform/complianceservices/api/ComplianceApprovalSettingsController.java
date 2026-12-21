package za.co.handyflow.platform.complianceservices.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.application.internal.ComplianceApprovalPolicyService;
import za.co.handyflow.platform.complianceservices.application.internal.ComplianceApprovalPolicyService.View;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@RestController
@RequestMapping("/api/v1/compliance-services/approval-settings")
@RequiredArgsConstructor
@Tag(name = "Compliance Services - Approval settings", description = "Whether people may approve their own work")
public class ComplianceApprovalSettingsController {

    private static final String READ = "hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')";
    private static final String ADMIN = "hasAuthority('COMPLIANCE_SERVICES_ADMIN')";

    private final ComplianceApprovalPolicyService service;
    private final FeatureGuard featureGuard;

    public record UpdateRequest(boolean strictSelfApproval) {}

    @GetMapping
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<View>> get() {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize(ADMIN)
    public ResponseEntity<ApiResponse<View>> put(@RequestBody UpdateRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Saved",
                service.put(TenantContext.getTenantIdAsObject(), request.strictSelfApproval(), TenantContext.getCurrentUserId())));
    }
}
