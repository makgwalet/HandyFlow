package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditCommitteeResponseService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditCommitteeResponseService.Overview;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Committee members acknowledge or question a report in a meeting pack. Needs AUDIT_COMMITTEE_READ alone; the head of audit answers. */
@RestController
@RequestMapping("/api/v1/internal-audit/committee/meetings/{meetingId}")
@RequiredArgsConstructor
@Tag(name = "Audit Committee Responses", description = "Acknowledgements and questions on the reports in a meeting pack")
public class AuditCommitteeResponseController {
    private final AuditCommitteeResponseService service;
    private final FeatureGuard featureGuard;

    public record NoteRequest(String note) {}
    public record QuestionRequest(String question) {}
    public record AnswerRequest(String answer) {}

    private <T> ResponseEntity<ApiResponse<T>> ok(T b) { return ResponseEntity.ok(ApiResponse.success(b)); }
    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID me() { return TenantContext.getCurrentUserId(); }

    @GetMapping("/responses")
    @PreAuthorize("hasAnyAuthority('AUDIT_COMMITTEE_READ','AUDIT_READ')")
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID meetingId) { featureGuard.requireModule("internal-audit"); return ok(service.overview(tenant(), meetingId, me())); }

    @PostMapping("/reports/{reportId}/acknowledge")
    @PreAuthorize("hasAuthority('AUDIT_COMMITTEE_READ')")
    public ResponseEntity<ApiResponse<Overview>> acknowledge(@PathVariable UUID meetingId, @PathVariable UUID reportId, @RequestBody(required = false) NoteRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.acknowledge(tenant(), meetingId, reportId, r == null ? null : r.note(), me()));
    }

    @PostMapping("/reports/{reportId}/questions")
    @PreAuthorize("hasAuthority('AUDIT_COMMITTEE_READ')")
    public ResponseEntity<ApiResponse<Overview>> ask(@PathVariable UUID meetingId, @PathVariable UUID reportId, @RequestBody QuestionRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.ask(tenant(), meetingId, reportId, r.question(), me()));
    }

    @PostMapping("/responses/{responseId}/answer")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN','AUDIT_HEAD_APPROVE')")
    public ResponseEntity<ApiResponse<Overview>> answer(@PathVariable UUID meetingId, @PathVariable UUID responseId, @RequestBody AnswerRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.answer(tenant(), meetingId, responseId, r.answer(), me()));
    }
}
