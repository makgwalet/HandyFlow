package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyInterviewService;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Interviews on a role and the log of messages to a candidate. */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency interviews", description = "Book interviews and keep a note of what was said to candidates")
public class RecruitmentAgencyInterviewController {

    private static final String READ = "hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')";
    private static final String CANDIDATE_READ = "hasAnyAuthority('RECRUITMENTAGENCY_CANDIDATE_READ','RECRUITMENTAGENCY_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('RECRUITMENTAGENCY_PLACEMENT_MANAGE','RECRUITMENTAGENCY_ADMIN')";

    private final RecruitmentAgencyInterviewService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/requisitions/{requisitionId}/interviews")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<InterviewResponse>>> forRole(@PathVariable UUID requisitionId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.forRole(TenantContext.getTenantIdAsObject(), requisitionId)));
    }

    @PostMapping("/requisitions/{requisitionId}/interviews")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<BookedInterview>> book(@PathVariable UUID requisitionId, @Valid @RequestBody BookInterviewRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Interview booked",
                service.book(TenantContext.getTenantIdAsObject(), requisitionId, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/interviews/upcoming")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<InterviewResponse>>> upcoming(@RequestParam(defaultValue = "14") int days) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.upcoming(TenantContext.getTenantIdAsObject(), days)));
    }

    @PutMapping("/interviews/{id}")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<BookedInterview>> reschedule(@PathVariable UUID id, @Valid @RequestBody RescheduleInterviewRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Interview moved", service.reschedule(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/interviews/{id}/done")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<InterviewResponse>> done(@PathVariable UUID id, @RequestBody(required = false) FinishInterviewRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Marked done", service.finish(TenantContext.getTenantIdAsObject(), id, "DONE", req == null ? null : req.notes(), req != null && req.notifyCandidate(),
                req == null ? null : req.result(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PutMapping("/interviews/{id}/result")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<InterviewResponse>> result(@PathVariable UUID id, @RequestBody InterviewResultInput req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Result saved", service.recordResult(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserName())));
    }

    @PostMapping("/interviews/{id}/cancel")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<InterviewResponse>> cancel(@PathVariable UUID id, @RequestBody(required = false) FinishInterviewRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Cancelled", service.finish(TenantContext.getTenantIdAsObject(), id, "CANCELLED", req == null ? null : req.notes(), req != null && req.notifyCandidate(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/interviews/{id}/no-show")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<InterviewResponse>> noShow(@PathVariable UUID id, @RequestBody(required = false) FinishInterviewRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Marked no-show", service.finish(TenantContext.getTenantIdAsObject(), id, "NO_SHOW", req == null ? null : req.notes(), req != null && req.notifyCandidate(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/interviews/{id}/sms")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<InterviewResponse>> sms(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Text sent", service.sendSms(TenantContext.getTenantIdAsObject(), id,
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/interviews/{id}/invite")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<InterviewResponse>> invite(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Invitation sent", service.sendInvite(TenantContext.getTenantIdAsObject(), id,
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/candidates/{candidateId}/interviews")
    @PreAuthorize(CANDIDATE_READ)
    public ResponseEntity<ApiResponse<List<InterviewResponse>>> forCandidate(@PathVariable UUID candidateId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.forCandidate(TenantContext.getTenantIdAsObject(), candidateId)));
    }

    @GetMapping("/candidates/{candidateId}/messages")
    @PreAuthorize(CANDIDATE_READ)
    public ResponseEntity<ApiResponse<List<MessageResponse>>> messages(@PathVariable UUID candidateId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.messages(TenantContext.getTenantIdAsObject(), candidateId)));
    }

    @PostMapping("/candidates/{candidateId}/messages")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<MessageResponse>> logMessage(@PathVariable UUID candidateId, @Valid @RequestBody LogMessageRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Logged",
                service.logMessage(TenantContext.getTenantIdAsObject(), candidateId, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }
}
