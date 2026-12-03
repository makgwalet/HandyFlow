package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyCvReadService;
import za.co.handyflow.platform.recruitmentagency.dto.CvSuggestionsResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency CV reading", description = "Suggest candidate details from the stored CV")
public class RecruitmentAgencyCvReadController {

    private final RecruitmentAgencyCvReadService service;
    private final FeatureGuard featureGuard;

    /** Needs the same right as opening the CV, because it opens it (and is recorded in the access trail). Saves nothing. */
    @GetMapping("/candidates/{id}/cv-suggestions")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_CV','RECRUITMENTAGENCY_ADMIN')")
    @Operation(summary = "Read the CV and suggest details (nothing is saved)")
    public ResponseEntity<ApiResponse<CvSuggestionsResponse>> suggestions(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.suggestions(TenantContext.getTenantIdAsObject(), id,
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }
}
