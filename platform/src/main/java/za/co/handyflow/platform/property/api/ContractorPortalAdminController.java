package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.ContractorPortalService;
import za.co.handyflow.platform.property.application.internal.ContractorPortalService.Claim;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Staff side of the contractor links (PR-30). Under /maintenance/{id} so the property scope check applies. */
@RestController
@RequestMapping("/api/v1/property/maintenance/{requestId}")
@RequiredArgsConstructor
@Tag(name = "Property contractor links")
public class ContractorPortalAdminController {

    private final ContractorPortalService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/jobs/{jobId}/link")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> send(@PathVariable UUID requestId, @PathVariable UUID jobId) {
        featureGuard.requireModule("property");
        service.invite(TenantContext.getTenantIdAsObject(), requestId, jobId);
        return ResponseEntity.ok(ApiResponse.success(Map.of("sent", true)));
    }

    @GetMapping("/job-claims")
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Claim>>> claims(@PathVariable UUID requestId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.claims(TenantContext.getTenantIdAsObject(), requestId)));
    }
}
