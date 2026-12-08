package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditCommitteeMeetingService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditCommitteeMeetingService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** Committee meetings. Reading needs AUDIT_COMMITTEE_READ alone (or AUDIT_READ); preparing a meeting and recording decisions is for the head of audit. */
@RestController
@RequestMapping("/api/v1/internal-audit/committee/meetings")
@RequiredArgsConstructor
@Tag(name = "Audit Committee Meetings", description = "Meetings, the pack of issued reports and the decisions taken")
public class AuditCommitteeMeetingController {
    private final AuditCommitteeMeetingService service;
    private final FeatureGuard featureGuard;

    public record MeetingRequest(String title, LocalDate meetingDate, String agenda) {}
    public record ReportRequest(UUID reportId) {}
    public record DecisionRequest(String decision, String ownerName, LocalDate dueDate) {}
    public record DoneRequest(String note) {}

    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Johannesburg")); }
    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID me() { return TenantContext.getCurrentUserId(); }
    private <T> ResponseEntity<ApiResponse<T>> ok(T b) { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(b)); }

    private static final String READ = "hasAnyAuthority('AUDIT_COMMITTEE_READ','AUDIT_READ')";
    private static final String HEAD = "hasAnyAuthority('AUDIT_ADMIN','AUDIT_HEAD_APPROVE')";

    @GetMapping
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<MeetingRow>>> list() { featureGuard.requireModule("internal-audit"); return ok(service.list(tenant(), today())); }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<MeetingView>> get(@PathVariable UUID id) { featureGuard.requireModule("internal-audit"); return ok(service.get(tenant(), id, today())); }

    @GetMapping("/{id}/reports/{reportId}")
    @PreAuthorize(READ)
    @Operation(summary = "Read a report in the meeting's pack (issued reports only). Counted on the audit trail.")
    public ResponseEntity<ApiResponse<PackReportView>> report(@PathVariable UUID id, @PathVariable UUID reportId) { featureGuard.requireModule("internal-audit"); return ok(service.readReport(tenant(), id, reportId, me())); }

    @PostMapping
    @PreAuthorize(HEAD)
    public ResponseEntity<ApiResponse<MeetingView>> create(@RequestBody MeetingRequest r) { featureGuard.requireModule("internal-audit"); return ok(service.create(tenant(), r.title(), r.meetingDate(), r.agenda(), me(), today())); }

    @PutMapping("/{id}")
    @PreAuthorize(HEAD)
    public ResponseEntity<ApiResponse<MeetingView>> update(@PathVariable UUID id, @RequestBody MeetingRequest r) { featureGuard.requireModule("internal-audit"); return ok(service.update(tenant(), id, r.title(), r.meetingDate(), r.agenda(), me(), today())); }

    @PostMapping("/{id}/hold")
    @PreAuthorize(HEAD)
    @Operation(summary = "Mark a planned meeting as held. The pack is then fixed and decisions can be recorded.")
    public ResponseEntity<ApiResponse<MeetingView>> hold(@PathVariable UUID id) { featureGuard.requireModule("internal-audit"); return ok(service.move(tenant(), id, "HELD", me(), today())); }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(HEAD)
    public ResponseEntity<ApiResponse<MeetingView>> cancel(@PathVariable UUID id) { featureGuard.requireModule("internal-audit"); return ok(service.move(tenant(), id, "CANCELLED", me(), today())); }

    @PostMapping("/{id}/reports")
    @PreAuthorize(HEAD)
    @Operation(summary = "Put an issued report in the pack of a planned meeting")
    public ResponseEntity<ApiResponse<MeetingView>> addReport(@PathVariable UUID id, @RequestBody ReportRequest r) { featureGuard.requireModule("internal-audit"); return ok(service.addReport(tenant(), id, r.reportId(), me(), today())); }

    @DeleteMapping("/{id}/reports/{reportId}")
    @PreAuthorize(HEAD)
    public ResponseEntity<ApiResponse<MeetingView>> removeReport(@PathVariable UUID id, @PathVariable UUID reportId) { featureGuard.requireModule("internal-audit"); return ok(service.removeReport(tenant(), id, reportId, me(), today())); }

    @PostMapping("/{id}/decisions")
    @PreAuthorize(HEAD)
    public ResponseEntity<ApiResponse<MeetingView>> addDecision(@PathVariable UUID id, @RequestBody DecisionRequest r) { featureGuard.requireModule("internal-audit"); return ok(service.addDecision(tenant(), id, r.decision(), r.ownerName(), r.dueDate(), me(), today())); }

    @PostMapping("/{id}/decisions/{decisionId}/done")
    @PreAuthorize(HEAD)
    public ResponseEntity<ApiResponse<MeetingView>> done(@PathVariable UUID id, @PathVariable UUID decisionId, @RequestBody DoneRequest r) { featureGuard.requireModule("internal-audit"); return ok(service.markDone(tenant(), id, decisionId, r.note(), me(), today())); }
}
