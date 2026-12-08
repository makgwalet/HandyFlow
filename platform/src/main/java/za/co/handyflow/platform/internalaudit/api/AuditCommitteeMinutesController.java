package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditCommitteeMinutesService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditCommitteeMinutesService.Minutes;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Minutes of a held meeting. Committee members read; the head of audit writes and approves. Approved minutes are frozen. */
@RestController
@RequestMapping("/api/v1/internal-audit/committee/meetings/{meetingId}/minutes")
@RequiredArgsConstructor
@Tag(name = "Audit Committee Minutes", description = "Minutes of a held meeting, approved once and then frozen")
public class AuditCommitteeMinutesController {
    private final AuditCommitteeMinutesService service;
    private final FeatureGuard featureGuard;

    public record MinutesRequest(String body) {}

    private ResponseEntity<ApiResponse<Minutes>> ok(Minutes m) { return ResponseEntity.ok(ApiResponse.success(m)); }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_COMMITTEE_READ','AUDIT_READ')")
    public ResponseEntity<ApiResponse<Minutes>> get(@PathVariable UUID meetingId) { featureGuard.requireModule("internal-audit"); return ok(service.get(TenantContext.getTenantIdAsObject(), meetingId)); }

    @PutMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN','AUDIT_HEAD_APPROVE')")
    public ResponseEntity<ApiResponse<Minutes>> save(@PathVariable UUID meetingId, @RequestBody MinutesRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.save(TenantContext.getTenantIdAsObject(), meetingId, r.body(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/approve")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN','AUDIT_HEAD_APPROVE')")
    public ResponseEntity<ApiResponse<Minutes>> approve(@PathVariable UUID meetingId) {
        featureGuard.requireModule("internal-audit");
        return ok(service.approve(TenantContext.getTenantIdAsObject(), meetingId, TenantContext.getCurrentUserId()));
    }
}
