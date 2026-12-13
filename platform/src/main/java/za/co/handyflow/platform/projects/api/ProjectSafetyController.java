package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.projects.application.internal.ProjectSafetyService;
import za.co.handyflow.platform.projects.dto.SafetyDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** Health and safety register of one project. Reading needs PM_READ, recording PM_WRITE, closing an incident PM_APPROVE. */
@Validated
@RestController
@RequestMapping("/api/v1/projects/{projectId}/safety")
@RequiredArgsConstructor
@Tag(name = "Health and safety")
public class ProjectSafetyController {

    private final ProjectSafetyService service;

    @GetMapping
    @PreAuthorize("hasAuthority('PM_READ')")
    @Operation(summary = "Incidents with their corrective actions, toolbox talks and headline figures")
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID projectId) { return ok(service.overview(tenant(), projectId)); }

    @PostMapping("/incidents")
    @PreAuthorize("hasAuthority('PM_WRITE')")
    public ResponseEntity<ApiResponse<IncidentView>> create(@PathVariable UUID projectId, @Valid @RequestBody IncidentRequest req) {
        return ok(service.create(tenant(), projectId, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    @PutMapping("/incidents/{incidentId}")
    @PreAuthorize("hasAuthority('PM_WRITE')")
    public ResponseEntity<ApiResponse<IncidentView>> update(@PathVariable UUID projectId, @PathVariable UUID incidentId, @Valid @RequestBody IncidentRequest req) {
        return ok(service.update(tenant(), projectId, incidentId, req));
    }

    @PostMapping("/incidents/{incidentId}/investigate")
    @PreAuthorize("hasAuthority('PM_WRITE')")
    public ResponseEntity<ApiResponse<IncidentView>> investigate(@PathVariable UUID projectId, @PathVariable UUID incidentId) {
        return ok(service.investigate(tenant(), projectId, incidentId));
    }

    @PostMapping("/incidents/{incidentId}/close")
    @PreAuthorize("hasAuthority('PM_APPROVE')")
    @Operation(summary = "Close an incident: needs a root cause, every action done, and a report date when marked reportable")
    public ResponseEntity<ApiResponse<IncidentView>> close(@PathVariable UUID projectId, @PathVariable UUID incidentId) {
        return ok(service.close(tenant(), projectId, incidentId, TenantContext.getCurrentUserName()));
    }

    @PostMapping("/incidents/{incidentId}/actions")
    @PreAuthorize("hasAuthority('PM_WRITE')")
    public ResponseEntity<ApiResponse<IncidentView>> addAction(@PathVariable UUID projectId, @PathVariable UUID incidentId, @Valid @RequestBody ActionRequest req) {
        return ok(service.addAction(tenant(), projectId, incidentId, req));
    }

    @PostMapping("/incidents/{incidentId}/actions/{actionId}/done")
    @PreAuthorize("hasAuthority('PM_WRITE')")
    public ResponseEntity<ApiResponse<IncidentView>> done(@PathVariable UUID projectId, @PathVariable UUID incidentId, @PathVariable UUID actionId) {
        return ok(service.setActionDone(tenant(), projectId, incidentId, actionId, true));
    }

    @PostMapping("/incidents/{incidentId}/actions/{actionId}/reopen")
    @PreAuthorize("hasAuthority('PM_WRITE')")
    public ResponseEntity<ApiResponse<IncidentView>> reopen(@PathVariable UUID projectId, @PathVariable UUID incidentId, @PathVariable UUID actionId) {
        return ok(service.setActionDone(tenant(), projectId, incidentId, actionId, false));
    }

    @PostMapping("/toolbox-talks")
    @PreAuthorize("hasAuthority('PM_WRITE')")
    public ResponseEntity<ApiResponse<TalkView>> addTalk(@PathVariable UUID projectId, @Valid @RequestBody TalkRequest req) {
        return ok(service.addTalk(tenant(), projectId, req, TenantContext.getCurrentUserName()));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success("Success", body)); }
    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
}
