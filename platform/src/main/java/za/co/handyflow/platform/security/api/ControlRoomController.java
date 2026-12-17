// security/api/ControlRoomController.java

package za.co.handyflow.platform.security.api;

import za.co.handyflow.platform.security.application.internal.SiteScopeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.security.application.internal.ControlRoomService;
import za.co.handyflow.platform.security.domain.model.AlarmEvent;
import za.co.handyflow.platform.security.domain.model.Dispatch;
import za.co.handyflow.platform.security.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

@Tag(name = "Security - Control Room (Phase 3)")
@RestController
@RequestMapping("/api/v1/security")
@RequiredArgsConstructor
public class ControlRoomController {

    /** Optional so a hand-built controller still works; in the application it is always there. Limits a user to the sites in their scope. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.security.application.internal.SiteScopeService scope;

    /** A site outside the user's scope answers exactly like a site that does not exist. */
    private void site(UUID siteId) {
        za.co.handyflow.platform.security.application.internal.SiteScopeService.check(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), siteId);
    }

    /** For a list whose site is optional: a user limited to some sites must name one of them, the whole company may leave it out. */
    private void choice(UUID siteId) {
        za.co.handyflow.platform.security.application.internal.SiteScopeService.checkChoice(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), siteId);
    }

    /** For a view that spans every site and cannot be narrowed yet: only a user with the whole company may use it. */
    private void wholeCompany() {
        za.co.handyflow.platform.security.application.internal.SiteScopeService.checkUnrestricted(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId());
    }

    /** The sites the user may see, or null for the whole company. */
    private java.util.Set<UUID> allowed() {
        return SiteScopeService.allowedSites(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId());
    }

    /** A record that belongs to a site: one at a site outside the user's scope answers "not found". */
    private void child(za.co.handyflow.platform.security.application.internal.SiteScopeService.Kind kind, UUID id) {
        za.co.handyflow.platform.security.application.internal.SiteScopeService.checkChild(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), kind, id);
    }

    /** For a site that is optional in the request: leaving it out means the whole company. */
    private void optionalSite(UUID siteId) {
        za.co.handyflow.platform.security.application.internal.SiteScopeService.checkOptionalSite(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), siteId);
    }

    private final ControlRoomService controlRoomService;

    // ── Ingestion ──────────────────────────────────────────────────────────────

    @PostMapping("/alarm-events")
    @PreAuthorize("hasAuthority('SECURITY_CONTROL_ROOM')")
    @Operation(
            summary = "Ingest a new alarm event",
            description = """
            Webhook target for alarm panels, CCTV motion detection, drone
            observations, or manual entry. siteId is optional — some sources
            (a guard's duress trigger) aren't tied to a fixed site at the
            moment of ingestion. rawPayload stores the verbatim webhook body
            for reference, never parsed back out as a source of truth.
            """)
    public ResponseEntity<ApiResponse<AlarmEvent>> ingest(
            @Valid @RequestBody IngestAlarmEventRequest req) {
        optionalSite(req.siteId());
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(controlRoomService.ingest(tenantId, req)));
    }

    // ── Triage Queue ───────────────────────────────────────────────────────────

    @GetMapping("/alarm-events")
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "Open triage queue — events not yet resolved or dismissed")
    public ResponseEntity<ApiResponse<Page<AlarmEvent>>> getOpenQueue(Pageable pageable) {
        java.util.Set<UUID> allowed = allowed();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                controlRoomService.getOpenQueue(tenantId, pageable, allowed)));
    }

    @GetMapping("/sites/{siteId}/alarm-events")
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "All alarm events for a site (full history, not just open queue)")
    public ResponseEntity<ApiResponse<Page<AlarmEvent>>> getEventsForSite(
            @PathVariable UUID siteId, Pageable pageable) {
        site(siteId);
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                controlRoomService.getEventsForSite(tenantId, siteId, pageable)));
    }

    @PostMapping("/alarm-events/{id}/triage")
    @PreAuthorize("hasAuthority('SECURITY_CONTROL_ROOM')")
    @Operation(
            summary = "Triage an alarm event",
            description = "Control room operator reviews and confirms/adjusts severity. " +
                    "Moves status NEW → TRIAGED.")
    public ResponseEntity<ApiResponse<AlarmEvent>> triage(
            @PathVariable UUID id,
            @Valid @RequestBody TriageAlarmEventRequest req) {
        child(SiteScopeService.Kind.ALARM_EVENT, id);
        TenantId tenantId  = TenantContext.getTenantIdAsObject();
        UUID     operatorId = TenantContext.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(
                controlRoomService.triage(tenantId, id, operatorId, req)));
    }

    @PostMapping("/alarm-events/{id}/false-alarm")
    @PreAuthorize("hasAuthority('SECURITY_CONTROL_ROOM')")
    @Operation(summary = "Dismiss an alarm event as a false alarm — no dispatch needed")
    public ResponseEntity<ApiResponse<AlarmEvent>> markFalseAlarm(@PathVariable UUID id) {
        child(SiteScopeService.Kind.ALARM_EVENT, id);
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                controlRoomService.markFalseAlarm(tenantId, id)));
    }

    // ── Dispatch ───────────────────────────────────────────────────────────────

    @PostMapping("/alarm-events/{id}/dispatch")
    @PreAuthorize("hasAuthority('SECURITY_CONTROL_ROOM')")
    @Operation(
            summary = "Dispatch a response unit to an alarm event",
            description = "Creates a Dispatch row with dispatchedAt set to now. " +
                    "Moves the alarm event status to DISPATCHED.")
    public ResponseEntity<ApiResponse<DispatchResponse>> dispatch(
            @PathVariable UUID id,
            @Valid @RequestBody CreateDispatchRequest req) {
        child(SiteScopeService.Kind.ALARM_EVENT, id);
        TenantId tenantId  = TenantContext.getTenantIdAsObject();
        UUID     operatorId = TenantContext.getCurrentUserId();
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                controlRoomService.dispatch(tenantId, id, operatorId, req)));
    }

    @PostMapping("/dispatches/{id}/arrive")
    @PreAuthorize("hasAuthority('SECURITY_CONTROL_ROOM')")
    @Operation(summary = "Record the dispatched unit's arrival on-scene",
            description = "Drives the response-time SLA metric (dispatchedAt → arrivedAt).")
    public ResponseEntity<ApiResponse<DispatchResponse>> recordArrival(@PathVariable UUID id) {
        child(SiteScopeService.Kind.DISPATCH, id);
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                controlRoomService.recordArrival(tenantId, id)));
    }

    @PatchMapping("/dispatches/{id}/resolve")
    @PreAuthorize("hasAuthority('SECURITY_CONTROL_ROOM')")
    @Operation(
            summary = "Resolve a dispatch",
            description = """
            Drives the resolution-time SLA metric (dispatchedAt → resolvedAt).
            If outcome is RESOLVED or ESCALATED, automatically creates a linked
            Incident using the alarm event's site/severity/location — no need
            to re-enter the same context in a separate incident report.
            FALSE_ALARM and NO_ACTION_NEEDED outcomes do not create an incident.
            """)
    public ResponseEntity<ApiResponse<DispatchResponse>> resolveDispatch(
            @PathVariable UUID id,
            @Valid @RequestBody ResolveDispatchRequest req) {
        child(SiteScopeService.Kind.DISPATCH, id);
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                controlRoomService.resolveDispatch(tenantId, id, req)));
    }

    // ── Duress Trigger ─────────────────────────────────────────────────────────

    @PostMapping("/duress")
    @PreAuthorize("hasAuthority('SECURITY_CONTROL_ROOM')")
    @Operation(
            summary = "Trigger a duress event (panic)",
            description = """
            The highest-priority alarm source — severity is hard-set to
            CRITICAL regardless of any input, and no triage step is required
            before dispatch. This is the control-room (supervisor) entry for an operator
            raising a panic on a guard's behalf, so it needs SECURITY_MANAGE. A guard in
            distress uses POST /api/v1/guard/duress (SECURITY_GUARD, identity from the
            token), which is the path that must work without elevated permissions.
            Optionally links to a protection detail if the duress occurred during a CP
            engagement.
            """)
    public ResponseEntity<ApiResponse<AlarmEvent>> triggerDuress(
            @Valid @RequestBody TriggerDuressRequest req) {
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(controlRoomService.triggerDuress(tenantId, req)));
    }

    // ── Queries ────────────────────────────────────────────────────────────────

    @GetMapping("/dispatches/open")
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "All currently open (unresolved) dispatches — the active-response view")
    public ResponseEntity<ApiResponse<List<Dispatch>>> getOpenDispatches() {
        java.util.Set<UUID> allowed = allowed();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                controlRoomService.getOpenDispatches(tenantId, allowed)));
    }

    @GetMapping("/alarm-events/{id}/dispatches")
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "All dispatches for an alarm event (history, including re-dispatches)")
    public ResponseEntity<ApiResponse<List<Dispatch>>> getDispatchesForEvent(
            @PathVariable UUID id) {
        child(SiteScopeService.Kind.ALARM_EVENT, id);
        return ResponseEntity.ok(ApiResponse.success(
                controlRoomService.getDispatchesForEvent(TenantContext.getTenantIdAsObject(), id)));
    }
}