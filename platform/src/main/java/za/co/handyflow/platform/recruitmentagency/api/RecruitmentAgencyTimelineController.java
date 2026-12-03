package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyTimelineService;
import za.co.handyflow.platform.recruitmentagency.dto.TimelineDtos.TimelineResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Everything that happened to a candidate in one list. It shows messages, results and feedback, so it needs the candidate permission. */
@RestController
@RequestMapping("/api/v1/recruitment-agency/candidates/{candidateId}/timeline")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency candidate timeline", description = "One history of a candidate")
public class RecruitmentAgencyTimelineController {

    private final RecruitmentAgencyTimelineService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_CANDIDATE_READ','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<TimelineResponse>> timeline(@PathVariable UUID candidateId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.forCandidate(TenantContext.getTenantIdAsObject(), candidateId)));
    }
}
