package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditMethodologyService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditMethodologyService.*;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Methodology", description = "The company's own audit methodology in versions, mapped by the company to standards, and each engagement's record against it. Not a claim of conformity to any standard.")
public class AuditMethodologyController {
    private final AuditMethodologyService service;
    private final FeatureGuard featureGuard;
    private final EngagementAccess access;
    private final za.co.handyflow.platform.internalaudit.application.internal.AuditMethodologyEvidenceService evidence;

    public record VersionRequest(String label, String title, String summary, UUID copyFromVersionId) {}
    public record ItemRequest(String reference, String title, String requirement, String standardReference, String stage) {}
    public record PinRequest(UUID versionId) {}
    public record CheckRequest(String outcome, String note) {}

    private <T> ResponseEntity<ApiResponse<T>> ok(T body) { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(body)); }
    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID me() { return TenantContext.getCurrentUserId(); }

    public record CloseGateRequest(boolean requireComplete) {}

    @GetMapping("/settings/methodology-close-gate")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<CloseGateRequest>> closeGate() { featureGuard.requireModule("internal-audit"); return ok(new CloseGateRequest(service.closeGateOn(tenant().getValue()))); }

    @PutMapping("/settings/methodology-close-gate")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "Turn on or off the rule that an engagement cannot be closed while methodology requirements have no outcome")
    public ResponseEntity<ApiResponse<CloseGateRequest>> setCloseGate(@RequestBody CloseGateRequest r) {
        featureGuard.requireModule("internal-audit");
        service.setCloseGate(tenant(), r.requireComplete(), me());
        return ok(new CloseGateRequest(r.requireComplete()));
    }

    @GetMapping("/methodology")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<VersionRow>>> versions() { return ok(service.versions(tenant())); }

    @GetMapping("/methodology/{id}")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<VersionView>> get(@PathVariable UUID id) { featureGuard.requireModule("internal-audit"); return ok(service.get(tenant(), id)); }

    @PostMapping("/methodology")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "Start a draft version, optionally copying the requirements of an existing one")
    public ResponseEntity<ApiResponse<VersionView>> create(@RequestBody VersionRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.create(tenant(), r.label(), r.title(), r.summary(), r.copyFromVersionId(), me()));
    }

    @PutMapping("/methodology/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    public ResponseEntity<ApiResponse<VersionView>> update(@PathVariable UUID id, @RequestBody VersionRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.update(tenant(), id, r.label(), r.title(), r.summary(), me()));
    }

    @DeleteMapping("/methodology/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "Delete a draft version. A published or retired version cannot be deleted.")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        service.delete(tenant(), id, me());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping("/methodology/{id}/items")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    public ResponseEntity<ApiResponse<VersionView>> addItem(@PathVariable UUID id, @RequestBody ItemRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.addItem(tenant(), id, r.reference(), r.title(), r.requirement(), r.standardReference(), r.stage(), me()));
    }

    @PutMapping("/methodology/{id}/items/{itemId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    public ResponseEntity<ApiResponse<VersionView>> updateItem(@PathVariable UUID id, @PathVariable UUID itemId, @RequestBody ItemRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.updateItem(tenant(), id, itemId, r.reference(), r.title(), r.requirement(), r.standardReference(), r.stage(), me()));
    }

    @DeleteMapping("/methodology/{id}/items/{itemId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    public ResponseEntity<ApiResponse<VersionView>> removeItem(@PathVariable UUID id, @PathVariable UUID itemId) {
        featureGuard.requireModule("internal-audit");
        return ok(service.removeItem(tenant(), id, itemId, me()));
    }

    @PostMapping("/methodology/{id}/publish")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    @Operation(summary = "Publish a draft version (needs at least one requirement). The version published before it is retired; engagements keep the version they follow.")
    public ResponseEntity<ApiResponse<VersionView>> publish(@PathVariable UUID id) { featureGuard.requireModule("internal-audit"); return ok(service.publish(tenant(), id, me())); }

    @GetMapping("/engagements/{id}/methodology")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<EngagementView>> forEngagement(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.forEngagement(tenant(), id));
    }

    @PutMapping("/engagements/{id}/methodology/pin")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Follow the published version. Not allowed once results have been recorded against another version.")
    public ResponseEntity<ApiResponse<EngagementView>> pin(@PathVariable UUID id, @RequestBody PinRequest r) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.pin(tenant(), id, r.versionId(), me()));
    }

    @PutMapping("/engagements/{id}/methodology/items/{itemId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Record DONE, NOT_APPLICABLE or DEVIATION for a requirement (the last two need a reason of 10 to 500 characters); OPEN clears it")
    public ResponseEntity<ApiResponse<EngagementView>> record(@PathVariable UUID id, @PathVariable UUID itemId, @RequestBody CheckRequest r) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.record(tenant(), id, itemId, r.outcome(), r.note(), me()));
    }

    @GetMapping("/engagements/{id}/methodology/evidence")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "The workpaper files each requirement points at")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.internalaudit.application.internal.AuditMethodologyEvidenceService.EvidenceRow>>> evidenceList(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(evidence.list(tenant(), id)));
    }

    @PutMapping("/engagements/{id}/methodology/items/{itemId}/workpapers/{workpaperId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Point a requirement at a workpaper file of this engagement. A pointer only: the outcome is still recorded by a person.")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.internalaudit.application.internal.AuditMethodologyEvidenceService.EvidenceRow>>> linkEvidence(@PathVariable UUID id, @PathVariable UUID itemId, @PathVariable UUID workpaperId) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(evidence.link(tenant(), id, itemId, workpaperId, me())));
    }

    @DeleteMapping("/engagements/{id}/methodology/items/{itemId}/workpapers/{workpaperId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.internalaudit.application.internal.AuditMethodologyEvidenceService.EvidenceRow>>> unlinkEvidence(@PathVariable UUID id, @PathVariable UUID itemId, @PathVariable UUID workpaperId) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(evidence.unlink(tenant(), id, itemId, workpaperId, me())));
    }

    @GetMapping("/engagements/{id}/methodology/steps")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "The programme steps each requirement points at")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.internalaudit.application.internal.AuditMethodologyEvidenceService.StepRow>>> stepLinks(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(evidence.steps(tenant(), id)));
    }

    @PutMapping("/engagements/{id}/methodology/items/{itemId}/steps/{stepId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Point a requirement at a programme step of this engagement. A pointer only: the outcome is still recorded by a person.")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.internalaudit.application.internal.AuditMethodologyEvidenceService.StepRow>>> linkStep(@PathVariable UUID id, @PathVariable UUID itemId, @PathVariable UUID stepId) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(evidence.linkStep(tenant(), id, itemId, stepId, me())));
    }

    @DeleteMapping("/engagements/{id}/methodology/items/{itemId}/steps/{stepId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.internalaudit.application.internal.AuditMethodologyEvidenceService.StepRow>>> unlinkStep(@PathVariable UUID id, @PathVariable UUID itemId, @PathVariable UUID stepId) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(evidence.unlinkStep(tenant(), id, itemId, stepId, me())));
    }
}
