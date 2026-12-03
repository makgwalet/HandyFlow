package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyFeedbackService;
import za.co.handyflow.platform.recruitmentagency.dto.FeedbackDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** What clients said about a candidate. Reading needs the candidate permission; recording what a client said needs placement management. */
@RestController
@RequestMapping("/api/v1/recruitment-agency/candidates/{candidateId}/client-feedback")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency client feedback", description = "What clients said about candidates put forward to them")
public class RecruitmentAgencyFeedbackController {

    private final RecruitmentAgencyFeedbackService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_CANDIDATE_READ','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<FeedbackResponse>>> list(@PathVariable UUID candidateId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.forCandidate(TenantContext.getTenantIdAsObject(), candidateId)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_PLACEMENT_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<FeedbackResponse>> record(@PathVariable UUID candidateId, @RequestBody RecordFeedbackRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Feedback saved",
                service.record(TenantContext.getTenantIdAsObject(), candidateId, req, TenantContext.getCurrentUserName())));
    }
}
