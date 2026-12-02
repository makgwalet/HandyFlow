package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyCandidateProfileService;
import za.co.handyflow.platform.recruitmentagency.dto.CandidateProfileDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruitment-agency/candidates/{candidateId}")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency", description = "Candidate profile: details, history, consent and activity")
public class RecruitmentAgencyCandidateProfileController {

    private final RecruitmentAgencyCandidateProfileService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/profile")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_CANDIDATE_READ','RECRUITMENTAGENCY_ADMIN')")
    @Operation(summary = "The whole candidate page in one call")
    public ResponseEntity<ApiResponse<CandidateProfileResponse>> profile(@PathVariable UUID candidateId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.profile(TenantContext.getTenantIdAsObject(), candidateId)));
    }

    @PutMapping("/profile")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    @Operation(summary = "Save the candidate's details")
    public ResponseEntity<ApiResponse<CandidateProfileResponse>> update(@PathVariable UUID candidateId,
                                                                       @Valid @RequestBody UpdateCandidateProfileRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Candidate saved",
                service.update(TenantContext.getTenantIdAsObject(), candidateId, req)));
    }
}
