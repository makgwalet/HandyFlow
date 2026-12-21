package za.co.handyflow.platform.complianceservices.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.application.internal.ComplianceClientFlowService;
import za.co.handyflow.platform.complianceservices.dto.ClientFlowDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/compliance-services/clients")
@RequiredArgsConstructor
@Tag(name = "Compliance Services - Client flow", description = "Client counts, owner, one-page overview, and actions on many clients at once")
public class ComplianceClientFlowController {

    private static final String READ = "hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')";

    private final ComplianceClientFlowService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/counts")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Counts>> counts() {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(service.counts(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/{id}/overview")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(service.overview(TenantContext.getTenantIdAsObject(), id, LocalDate.now(BusinessTime.DEFAULT_ZONE))));
    }

    @PutMapping("/{id}/owner")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Void>> owner(@PathVariable UUID id, @RequestBody OwnerRequest request) {
        featureGuard.requireModule("complianceservices");
        service.assignOwner(TenantContext.getTenantIdAsObject(), id, request.userId(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @PostMapping("/bulk/owner")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<BulkResult>> bulkOwner(@RequestBody BulkOwnerRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(service.bulkAssignOwner(TenantContext.getTenantIdAsObject(), request.clientIds(), request.userId(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/bulk/generate-deadlines")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<BulkResult>> bulkGenerate(@RequestBody BulkRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(service.bulkGenerate(TenantContext.getTenantIdAsObject(), request.clientIds(), TenantContext.getCurrentUserId(),
                LocalDate.now(BusinessTime.DEFAULT_ZONE))));
    }
}
