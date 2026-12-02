package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyCandidatePortalService;
import za.co.handyflow.platform.recruitmentagency.dto.CandidatePortalDtos.*;
import jakarta.validation.Valid;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** The agency's side: invite a candidate to the portal, see who has access, take access away. */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency candidate portal access", description = "Invite candidates to their portal")
public class RecruitmentAgencyCandidateAccessController {

    private final RecruitmentAgencyCandidatePortalService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/candidates/{candidateId}/portal-access")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<CandidateAccessResponse>>> list(@PathVariable UUID candidateId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.listAccess(TenantContext.getTenantIdAsObject(), candidateId)));
    }

    @PostMapping("/candidates/{candidateId}/portal-access")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<CandidateAccessResponse>> invite(@PathVariable UUID candidateId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Invite sent",
                service.invite(TenantContext.getTenantIdAsObject(), candidateId, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/candidate-portal-access/{grantId}/revoke")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<CandidateAccessResponse>> revoke(@PathVariable UUID grantId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Access removed",
                service.revoke(TenantContext.getTenantIdAsObject(), grantId, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/requisitions/{id}/candidate-visibility")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RoleVisibilityResponse>> visibility(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.visibility(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/requisitions/{id}/candidate-visibility")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RoleVisibilityResponse>> setVisibility(@PathVariable UUID id, @Valid @RequestBody RoleVisibilityRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.setVisibility(TenantContext.getTenantIdAsObject(), id, req)));
    }
}
