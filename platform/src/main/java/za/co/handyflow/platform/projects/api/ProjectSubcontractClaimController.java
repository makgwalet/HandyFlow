package za.co.handyflow.platform.supplychain.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.projects.application.internal.ProjectSubcontractClaimService;
import za.co.handyflow.platform.projects.dto.SubcontractClaimDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Subcontractor claims. Under the "subcontracts" cost segment. Certifying and billing need PM_APPROVE; recording needs PM_WRITE. */
@Validated
@RestController
@RequestMapping("/api/v1/projects/{projectId}/subcontracts/claims")
@RequiredArgsConstructor
@Tag(name = "Subcontract claims")
public class ProjectSubcontractClaimController {

    private static final String READ    = "hasAuthority('PM_READ') and hasAuthority('PM_COST_READ')";
    private static final String WRITE   = "hasAuthority('PM_WRITE') and hasAuthority('PM_COST_READ')";
    private static final String APPROVE = "hasAuthority('PM_APPROVE') and hasAuthority('PM_COST_READ')";

    private final ProjectSubcontractClaimService service;

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<ClaimResponse>>> list(@PathVariable UUID projectId) { return ok(service.list(tenant(), projectId)); }

    @GetMapping("/{claimId}") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<ClaimDetail>> detail(@PathVariable UUID projectId, @PathVariable UUID claimId) {
        return ok(service.detail(tenant(), projectId, claimId));
    }

    @PostMapping @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<ClaimDetail>> start(@PathVariable UUID projectId, @Valid @RequestBody StartRequest req) {
        return ok(service.start(tenant(), projectId, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    @PutMapping("/{claimId}") @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<ClaimDetail>> update(@PathVariable UUID projectId, @PathVariable UUID claimId, @Valid @RequestBody UpdateRequest req) {
        return ok(service.update(tenant(), projectId, claimId, req));
    }

    @PostMapping("/{claimId}/certify") @PreAuthorize(APPROVE)
    public ResponseEntity<ApiResponse<ClaimDetail>> certify(@PathVariable UUID projectId, @PathVariable UUID claimId,
                                                            @Valid @RequestBody(required = false) CertifyRequest req) {
        return ok(service.certify(tenant(), projectId, claimId, req == null ? null : req.overrideReason(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    @PostMapping("/{claimId}/bill") @PreAuthorize(APPROVE)
    public ResponseEntity<ApiResponse<ClaimDetail>> bill(@PathVariable UUID projectId, @PathVariable UUID claimId,
                                                         @Valid @RequestBody(required = false) BillRequest req) {
        return ok(service.bill(tenant(), projectId, claimId, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    @PostMapping("/{claimId}/cancel") @PreAuthorize(APPROVE)
    public ResponseEntity<ApiResponse<ClaimDetail>> cancel(@PathVariable UUID projectId, @PathVariable UUID claimId) {
        return ok(service.cancel(tenant(), projectId, claimId));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success("Success", body)); }
    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
}
