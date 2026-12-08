package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementLifecycleService;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementLifecycleService.Lifecycle;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/engagements/{id}/lifecycle")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Engagement lifecycle", description = "Independence declarations, starting an engagement with approval, and moving it to reporting and closed")
public class AuditEngagementLifecycleController {
    private final EngagementLifecycleService service;
    private final FeatureGuard featureGuard;
    private final EngagementAccess access;

    public record DeclarationRequest(boolean hasConflict, String description) {}
    public record NoteRequest(String note) {}
    public record MoveRequest(String to, String reason) {}

    private ResponseEntity<ApiResponse<Lifecycle>> ok(Lifecycle l) { return ResponseEntity.ok(ApiResponse.success(l)); }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Where the engagement is: status, what stops it starting, each team member's declaration, and the latest start request")
    public ResponseEntity<ApiResponse<Lifecycle>> get(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.view(TenantContext.getTenantIdAsObject(), id));
    }

    @PostMapping("/declaration")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Declare whether you have a conflict of interest on this engagement. Only for yourself, and only if you are on the team. A conflict needs a description.")
    public ResponseEntity<ApiResponse<Lifecycle>> declare(@PathVariable UUID id, @RequestBody DeclarationRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.declare(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req.hasConflict(), req.description()));
    }

    @PostMapping("/start-requests")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Ask to start fieldwork. Needs objectives, scope, a lead on the team and a declaration from every member. A different approver decides.")
    public ResponseEntity<ApiResponse<Lifecycle>> requestStart(@PathVariable UUID id, @RequestBody(required = false) NoteRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.requestStart(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.note(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/start-requests/{requestId}/approve")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE', 'AUDIT_PLAN_APPROVE')")
    @Operation(summary = "Approve the start. The requester needs a recorded reason to approve their own request; declared conflicts also need a recorded reason.")
    public ResponseEntity<ApiResponse<Lifecycle>> approve(@PathVariable UUID id, @PathVariable UUID requestId, @RequestBody(required = false) NoteRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.approveStart(TenantContext.getTenantIdAsObject(), id, requestId, req == null ? null : req.note(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/start-requests/{requestId}/reject")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE', 'AUDIT_PLAN_APPROVE')")
    public ResponseEntity<ApiResponse<Lifecycle>> reject(@PathVariable UUID id, @PathVariable UUID requestId, @RequestBody NoteRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.rejectStart(TenantContext.getTenantIdAsObject(), id, requestId, req.note(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/start-requests/{requestId}/withdraw")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    public ResponseEntity<ApiResponse<Lifecycle>> withdraw(@PathVariable UUID id, @PathVariable UUID requestId) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.withdrawStart(TenantContext.getTenantIdAsObject(), id, requestId, TenantContext.getCurrentUserId()));
    }

    @PostMapping("/move")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Move to REPORTING, back to FIELDWORK (with a reason), or close from REPORTING (needs an issued report, or a reason)")
    public ResponseEntity<ApiResponse<Lifecycle>> move(@PathVariable UUID id, @RequestBody MoveRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.move(TenantContext.getTenantIdAsObject(), id, req.to(), req.reason(), TenantContext.getCurrentUserId()));
    }
}
