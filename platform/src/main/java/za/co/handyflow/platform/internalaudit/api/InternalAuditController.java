package za.co.handyflow.platform.internalaudit.api;

import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditFindingResponseLog;
import za.co.handyflow.platform.internalaudit.application.internal.AuditPlanChangeLog;
import za.co.handyflow.platform.internalaudit.application.internal.InternalAuditService;
import za.co.handyflow.platform.internalaudit.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/**
 * Internal Audit Phase 1, per the design agreed with the product owner
 * across several rounds of scoping: Audit Universe, hybrid risk scoring
 * (system-calculated + auditor override, with a required justification
 * whenever they diverge), Annual Audit Plan, and Engagement shell with
 * engagement-scoped role assignments (deliberately separate from the
 * AUDIT_READ/AUDIT_MANAGE/AUDIT_ADMIN system permissions below — see
 * EngagementAssignment's own class comment).
 * <p>
 * Deliberately NOT in this controller (later phases, per the agreed
 * phased build): planning-detail fields on the engagement (objectives/
 * scope/audit criteria), the full materiality model, workpapers
 * (Phase 2); GL sampling against AccJournalEntry, sampling plans,
 * testing, exceptions (Phase 3); findings, remediation tracking, and
 * report sign-off via ApprovalFacade (Phase 4).
 */
@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit", description = "Risk-based internal audit planning — Phase 1")
public class InternalAuditController {

    private final InternalAuditService auditService;
    private final FeatureGuard featureGuard;
    private final EngagementAccess access;
    private final za.co.handyflow.platform.internalaudit.application.internal.FieldworkGate gate;

    // ── Universe ─────────────────────────────────────────────────────────────

    @GetMapping("/universe")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<UniverseEntryResponse>>> getUniverse() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(auditService.getUniverse(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/universe")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_UNIVERSE_MANAGE')")
    public ResponseEntity<ApiResponse<UniverseEntryResponse>> createUniverseEntry(
            @Valid @RequestBody CreateUniverseEntryRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.createUniverseEntry(TenantContext.getTenantIdAsObject(), req,
                        TenantContext.getCurrentUserId())));
    }

    @PutMapping("/universe/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_UNIVERSE_MANAGE')")
    public ResponseEntity<ApiResponse<UniverseEntryResponse>> updateUniverseEntry(
            @PathVariable UUID id, @Valid @RequestBody CreateUniverseEntryRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(
                auditService.updateUniverseEntry(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/universe/{id}/deactivate")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_UNIVERSE_MANAGE')")
    public ResponseEntity<ApiResponse<Void>> deactivateUniverseEntry(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        auditService.deactivateUniverseEntry(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    // ── Risk Assessment ──────────────────────────────────────────────────────

    @GetMapping("/universe/{id}/risk-assessments")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<RiskAssessmentResponse>>> getRiskHistory(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(
                auditService.getRiskHistory(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/universe/{id}/risk-assessments")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_UNIVERSE_MANAGE')")
    @Operation(summary = "Record a new risk assessment",
            description = "timeSinceLastAuditScore is calculated server-side from the universe entry's own lastAuditDate, " +
                    "not supplied by the caller — the one V1 input that's genuinely derivable from data.")
    public ResponseEntity<ApiResponse<RiskAssessmentResponse>> createRiskAssessment(
            @PathVariable UUID id, @Valid @RequestBody CreateRiskAssessmentRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.createRiskAssessment(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/risk-assessments/{id}/override")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_OVERRIDE')")
    @Operation(summary = "Set the final audit risk, overriding the system-calculated value",
            description = "A reason is required whenever finalAuditRisk genuinely differs from the system-calculated risk — enforced in the domain model, not just this layer. "
                    + "Refused with 409 SECOND_PERSON_REQUIRED once the area is in an approved or active annual plan: use POST /risk-assessments/{id}/override-requests instead.")
    public ResponseEntity<ApiResponse<RiskAssessmentResponse>> overrideRisk(
            @PathVariable UUID id, @Valid @RequestBody OverrideRiskRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(
                auditService.overrideRisk(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }

    // ── Annual Plan ──────────────────────────────────────────────────────────

    @GetMapping("/plans")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<AnnualPlanResponse>>> getAnnualPlans() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(auditService.getAnnualPlans(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/plans/{id}")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<AnnualPlanResponse>> getAnnualPlan(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(
                auditService.getAnnualPlan(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/plans")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_PLAN_MANAGE')")
    public ResponseEntity<ApiResponse<AnnualPlanResponse>> createAnnualPlan(
            @Valid @RequestBody CreateAnnualPlanRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.createAnnualPlan(TenantContext.getTenantIdAsObject(), req,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/plans/{id}/approve")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_PLAN_APPROVE')")
    @Operation(summary = "Approve the annual plan", description = "A Head of Internal Audit action, per the agreed role model — gated on AUDIT_PLAN_APPROVE or AUDIT_ADMIN, not AUDIT_MANAGE.")
    public ResponseEntity<ApiResponse<AnnualPlanResponse>> approveAnnualPlan(
            @PathVariable UUID id, @Valid @RequestBody(required = false) za.co.handyflow.platform.internalaudit.dto.ApprovePlanRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(
                auditService.approveAnnualPlan(TenantContext.getTenantIdAsObject(), id,
                        TenantContext.getCurrentUserId(), req == null ? null : req.reason())));
    }

    @PostMapping("/plans/{id}/entries")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_PLAN_MANAGE')")
    public ResponseEntity<ApiResponse<PlanEntryResponse>> addPlanEntry(
            @PathVariable UUID id, @Valid @RequestBody AddPlanEntryRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.addPlanEntry(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/plans/{id}/entries/{entryId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_PLAN_MANAGE')")
    @Operation(summary = "Change a plan entry's quarter, rationale or status. Draft plans only: once the plan is approved, use POST /plans/{id}/change-requests (409 SECOND_PERSON_REQUIRED).")
    public ResponseEntity<ApiResponse<PlanEntryResponse>> updatePlanEntry(
            @PathVariable UUID id, @PathVariable UUID entryId, @Valid @RequestBody UpdatePlanEntryRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(
                auditService.updatePlanEntry(TenantContext.getTenantIdAsObject(), id, entryId, req, TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/plans/{id}/entries/{entryId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_PLAN_MANAGE')")
    @Operation(summary = "Remove an entry from a draft plan. Entries of an approved plan are marked Deferred instead.")
    public ResponseEntity<ApiResponse<Void>> removePlanEntry(@PathVariable UUID id, @PathVariable UUID entryId) {
        featureGuard.requireModule("internal-audit");
        auditService.removePlanEntry(TenantContext.getTenantIdAsObject(), id, entryId, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/plans/{id}/changes")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Change history of an annual plan, newest first")
    public ResponseEntity<ApiResponse<List<AuditPlanChangeLog.Change>>> planChanges(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(auditService.planChanges(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── Engagement ───────────────────────────────────────────────────────────

    @GetMapping("/engagements")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<EngagementResponse>>> getEngagements() {
        featureGuard.requireModule("internal-audit");
        var visible = access.visibleIds();
        var all = auditService.getEngagements(TenantContext.getTenantIdAsObject());
        return ResponseEntity.ok(ApiResponse.success(visible == null ? all : all.stream().filter(e -> visible.contains(e.id())).toList()));
    }

    @PostMapping("/engagements")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    public ResponseEntity<ApiResponse<EngagementResponse>> createEngagement(
            @Valid @RequestBody CreateEngagementRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.createEngagement(TenantContext.getTenantIdAsObject(), req,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/engagements/{id}/assignments")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Assign a user an engagement-scoped audit role",
            description = "Deliberately separate from system permissions — the same user can hold a different role on a different engagement. See EngagementAssignment's own class comment.")
    public ResponseEntity<ApiResponse<EngagementAssignmentResponse>> assignRole(
            @PathVariable UUID id, @Valid @RequestBody AssignEngagementRoleRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.assignRole(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }

    // ── Phase 2: Planning detail + Materiality ──────────────────────────────────

    @PutMapping("/engagements/{id}/planning")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Set engagement planning detail and the engagement-level materiality thresholds")
    public ResponseEntity<ApiResponse<EngagementResponse>> updatePlanning(
            @PathVariable UUID id, @RequestBody UpdatePlanningRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.updatePlanning(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/engagements/{id}/specific-materiality")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Add an optional account/GL-segment-specific materiality threshold",
            description = "Only created when the auditor decides a specific account genuinely needs its own threshold — not a required per-account configuration step.")
    public ResponseEntity<ApiResponse<SpecificMaterialityResponse>> addSpecificMateriality(
            @PathVariable UUID id, @Valid @RequestBody AddSpecificMaterialityRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.addSpecificMateriality(TenantContext.getTenantIdAsObject(), id, req)));
    }

    // ── Phase 2: Workpapers ──────────────────────────────────────────────────────
    // Direct structural mirror of AccWorkpaperController — see
    // InternalAuditService's own comment on this section for the fuller
    // reasoning.

    @PostMapping("/engagements/{id}/workpaper-folders")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_WORKPAPER_MANAGE')")
    public ResponseEntity<ApiResponse<WorkpaperFolderResponse>> createWorkpaperFolder(
            @PathVariable UUID id, @Valid @RequestBody CreateWorkpaperFolderRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.createWorkpaperFolder(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/engagements/{id}/workpaper-folders")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<WorkpaperFolderResponse>>> getWorkpaperFolders(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.getWorkpaperFolders(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/engagements/{id}/workpaper-files")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_WORKPAPER_MANAGE')")
    public ResponseEntity<ApiResponse<WorkpaperFileResponse>> uploadWorkpaperFile(
            @PathVariable UUID id, @Valid @RequestBody UploadWorkpaperFileRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        gate.requireStarted(id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.uploadWorkpaperFile(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/engagements/{id}/workpaper-folders/{folderId}/files")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<WorkpaperFileResponse>>> getWorkpaperFiles(
            @PathVariable UUID id, @PathVariable UUID folderId) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.getWorkpaperFiles(TenantContext.getTenantIdAsObject(), folderId)));
    }

    @GetMapping("/engagements/{id}/workpaper-folders/{folderId}/files/deleted")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<WorkpaperFileResponse>>> getDeletedWorkpaperFiles(
            @PathVariable UUID id, @PathVariable UUID folderId) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.getDeletedWorkpaperFiles(TenantContext.getTenantIdAsObject(), folderId)));
    }

    @PostMapping("/workpaper-files/{fileId}/status")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_WORKPAPER_REVIEW')")
    @Operation(summary = "Advance or reopen a workpaper file's review status",
            description = "action is one of PREPARE | REVIEW | SIGN_OFF | REOPEN — maps directly onto the file's own state machine. The preparer cannot review, and neither preparer nor reviewer can sign off (409 SEGREGATION_OF_DUTIES); an audit administrator may record an exception with a reason.")
    public ResponseEntity<ApiResponse<WorkpaperFileResponse>> updateWorkpaperFileStatus(
            @PathVariable UUID fileId, @Valid @RequestBody UpdateWorkpaperStatusRequest req,
            org.springframework.security.core.Authentication auth) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.WORKPAPER, fileId);
        var held = auth.getAuthorities().stream().map(a -> a.getAuthority()).collect(java.util.stream.Collectors.toSet());
        if (!za.co.handyflow.platform.internalaudit.application.internal.AuditPermissionRules.mayDoWorkpaperAction(req.action(), held))
            throw new za.co.handyflow.platform.shared.HandyFlowException("You may review and sign off workpapers, but not prepare or reopen them.",
                    org.springframework.http.HttpStatus.FORBIDDEN, "ACTION_NOT_PERMITTED");
        boolean mayWaive = held.contains("AUDIT_ADMIN") || held.contains("AUDIT_HEAD_APPROVE");
        return ResponseEntity.ok(ApiResponse.success(
                auditService.updateWorkpaperFileStatus(TenantContext.getTenantIdAsObject(), fileId, req,
                        TenantContext.getCurrentUserId(), mayWaive)));
    }

    @DeleteMapping("/workpaper-files/{fileId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_WORKPAPER_MANAGE')")
    public ResponseEntity<ApiResponse<Void>> deleteWorkpaperFile(@PathVariable UUID fileId) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.WORKPAPER, fileId);
        auditService.deleteWorkpaperFile(TenantContext.getTenantIdAsObject(), fileId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping("/workpaper-files/{fileId}/restore")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_WORKPAPER_MANAGE')")
    public ResponseEntity<ApiResponse<WorkpaperFileResponse>> restoreWorkpaperFile(@PathVariable UUID fileId) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.WORKPAPER, fileId);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.restoreWorkpaperFile(TenantContext.getTenantIdAsObject(), fileId)));
    }

    // ── Phase 3: GL Sampling & Testing ──────────────────────────────────────────

    @PostMapping("/engagements/{id}/sampling-plans")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_TESTING_MANAGE')")
    @Operation(summary = "Create a sampling plan and draw the sample",
            description = "Population is calculated server-side from posted journal entries in the given period. The sample is drawn immediately using random selection.")
    public ResponseEntity<ApiResponse<SamplingPlanResponse>> createSamplingPlan(
            @PathVariable UUID id, @Valid @RequestBody CreateSamplingPlanRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        gate.requireStarted(id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.createSamplingPlan(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }

    @GetMapping("/engagements/{id}/sampling-plans")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<SamplingPlanResponse>>> getSamplingPlans(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.getSamplingPlans(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/sampling-plans/{id}/review")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_TESTING_MANAGE')")
    @Operation(summary = "Review and finalize a sampling plan")
    public ResponseEntity<ApiResponse<SamplingPlanResponse>> reviewSamplingPlan(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.SAMPLING_PLAN, id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.reviewSamplingPlan(TenantContext.getTenantIdAsObject(), id,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/sample-items/{id}/tests")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_TESTING_MANAGE')")
    public ResponseEntity<ApiResponse<AuditTestResponse>> createTest(
            @PathVariable UUID id, @Valid @RequestBody CreateAuditTestRequest req) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.SAMPLE_ITEM, id);
        gate.requireStartedFor(EngagementAccess.Kind.SAMPLE_ITEM, id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.createTest(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/tests/{id}/result")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_TESTING_MANAGE')")
    public ResponseEntity<ApiResponse<AuditTestResponse>> recordTestResult(
            @PathVariable UUID id, @Valid @RequestBody RecordTestResultRequest req) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.TEST, id);
        gate.requireStartedFor(EngagementAccess.Kind.TEST, id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.recordTestResult(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/tests/{id}/exceptions")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_TESTING_MANAGE')")
    @Operation(summary = "Raise an exception against a test",
            description = "severity is independent of the engagement/sampling plan's own risk level — never derived from it, per the agreed hard constraint.")
    public ResponseEntity<ApiResponse<AuditExceptionResponse>> raiseException(
            @PathVariable UUID id, @Valid @RequestBody RaiseExceptionRequest req) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.TEST, id);
        gate.requireStartedFor(EngagementAccess.Kind.TEST, id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.raiseException(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/exceptions/{id}/dismiss")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_TESTING_MANAGE')")
    public ResponseEntity<ApiResponse<AuditExceptionResponse>> dismissException(
            @PathVariable UUID id, @Valid @RequestBody DismissExceptionRequest req) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.EXCEPTION, id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.dismissException(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/engagements/{id}/exceptions")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "All exceptions across every sampling plan for this engagement")
    public ResponseEntity<ApiResponse<List<AuditExceptionResponse>>> getExceptions(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.getExceptionsForEngagement(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── Phase 4: Findings, Remediation, Report Sign-off ─────────────────────────

    @PostMapping("/engagements/{id}/findings")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_FINDING_MANAGE')")
    @Operation(summary = "Raise a finding — directly, or by promoting an exception",
            description = "sourceExceptionId is optional. When set, the referenced exception is atomically promoted (status -> PROMOTED_TO_FINDING) in the same call.")
    public ResponseEntity<ApiResponse<FindingResponse>> createFinding(
            @PathVariable UUID id, @Valid @RequestBody CreateFindingRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        gate.requireStarted(id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.createFinding(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }

    @GetMapping("/engagements/{id}/findings")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<FindingResponse>>> getFindings(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.getFindings(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/findings/{id}/management-response")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_FINDING_MANAGE')")
    @Operation(summary = "Record the auditee's management response to a finding")
    public ResponseEntity<ApiResponse<FindingResponse>> recordManagementResponse(
            @PathVariable UUID id, @Valid @RequestBody RecordManagementResponseRequest req) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.recordManagementResponse(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/findings/{id}/management-responses")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Every management response recorded for a finding, newest first")
    public ResponseEntity<ApiResponse<List<AuditFindingResponseLog.Entry>>> findingResponses(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        return ResponseEntity.ok(ApiResponse.success(auditService.findingResponses(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/findings/{id}/resolve")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_FINDING_MANAGE')")
    public ResponseEntity<ApiResponse<FindingResponse>> resolveFinding(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.resolveFinding(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/findings/{id}/close")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_FINDING_CLOSE')")
    @Operation(summary = "Close a resolved finding", description = "AUDIT_ADMIN-gated — closing is a final sign-off action, matching the same tier as approving the annual plan.")
    public ResponseEntity<ApiResponse<FindingResponse>> closeFinding(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.closeFinding(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/findings/{id}/reopen")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_FINDING_MANAGE')")
    public ResponseEntity<ApiResponse<FindingResponse>> reopenFinding(
            @PathVariable UUID id, @Valid @RequestBody ReopenFindingRequest req) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.reopenFinding(TenantContext.getTenantIdAsObject(), id, req)));
    }

    // FIX: closes the confirmed "no internal-audit engine reachable by
    // an external auditor" gap. AUDIT_ADMIN, matching closeFinding()'s
    // own tier immediately above — sharing is at least as consequential
    // as closing, arguably more so given it exposes data externally.
    @PostMapping("/findings/{id}/share-externally")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_EXTERNAL_SHARE')")
    @Operation(summary = "Share a CLOSED finding with this business's external auditor",
            description = "Requires the acting user to hold Head of Internal Audit on this finding's own " +
                    "engagement — a tenant-wide AUDIT_ADMIN permission alone is not sufficient.")
    public ResponseEntity<ApiResponse<FindingResponse>> shareFindingExternally(
            @PathVariable UUID id, @Valid @RequestBody ShareFindingRequest req) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.shareFindingExternally(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/findings/{id}/withdraw-sharing")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_FINDING_MANAGE')")
    @Operation(summary = "Withdraw a previously-shared finding from external auditor visibility")
    public ResponseEntity<ApiResponse<FindingResponse>> withdrawExternalSharing(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.withdrawExternalSharing(TenantContext.getTenantIdAsObject(), id,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/engagements/{id}/report/submit")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_REPORT_MANAGE')")
    @Operation(summary = "Submit the engagement report for sign-off",
            description = "Routed to whoever holds the Head of Internal Audit role on this specific engagement (EngagementAssignment), not a tenant-wide rule.")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.approvals.dto.ApprovalRequestResponse>> submitReportForApproval(
            @PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        gate.requireStarted(id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                auditService.submitReportForApproval(TenantContext.getTenantIdAsObject(), id,
                        TenantContext.getCurrentUserId())));
    }

    public record AmendReportRequest(String reason) {}

    @PostMapping("/engagements/{id}/report/amend")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_REPORT_MANAGE')")
    @Operation(summary = "Reopen a locked engagement for changes",
            description = "Head of Internal Audit on this engagement only. The reason is recorded; resubmitting the report locks the engagement again.")
    public ResponseEntity<ApiResponse<ReportSignOffStatusResponse>> amendReport(@PathVariable UUID id, @RequestBody AmendReportRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success("Reopened for amendment",
                auditService.amendReport(TenantContext.getTenantIdAsObject(), id, req.reason(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/engagements/{id}/report/status")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<ReportSignOffStatusResponse>> getReportApprovalStatus(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(
                auditService.getReportApprovalStatus(TenantContext.getTenantIdAsObject(), id)));
    }
}
