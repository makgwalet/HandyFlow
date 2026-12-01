package za.co.handyflow.platform.complianceservices.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.application.internal.ClientTenderApprovalService;
import za.co.handyflow.platform.complianceservices.dto.ClientTenderApprovalResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** The practice's view of the client's approval of a client tender. The client gives it in the portal; the practice cannot give it for them. */
@RestController
@RequestMapping("/api/v1/compliance-services/tenders/{tenderId}/client-approval")
@RequiredArgsConstructor
@Tag(name = "Compliance Services - Client tender approval", description = "Where a client tender stands on the client's approval")
public class ClientTenderApprovalController {

    private final ClientTenderApprovalService service;
    private final FeatureGuard featureGuard;

    public record RequiredRequest(@jakarta.validation.constraints.NotNull Boolean required, @jakarta.validation.constraints.Size(max = 2000) String reason) {}

    @GetMapping
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<ClientTenderApprovalResponse>> status(@PathVariable UUID tenderId) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(service.status(TenantContext.getTenantIdAsObject(), tenderId)));
    }

    @PutMapping("/required")
    @PreAuthorize("hasAuthority('COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<ClientTenderApprovalResponse>> setRequired(@PathVariable UUID tenderId, @Valid @RequestBody RequiredRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(service.setRequired(TenantContext.getTenantIdAsObject(), tenderId, request.required(), request.reason(),
                TenantContext.getCurrentUserId())));
    }
}
