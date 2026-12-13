package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.projects.application.internal.ProjectPermitService;
import za.co.handyflow.platform.projects.dto.PermitDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** Permits to work and site inductions. Reading needs PM_READ, recording PM_WRITE, closing or cancelling a permit PM_APPROVE. */
@Validated
@RestController
@RequestMapping("/api/v1/projects/{projectId}/safety")
@RequiredArgsConstructor
@Tag(name = "Health and safety")
public class ProjectPermitController {

    private final ProjectPermitService service;

    @GetMapping("/permits-overview")
    @PreAuthorize("hasAuthority('PM_READ')")
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID projectId) { return ok(service.overview(tenant(), projectId)); }

    @PostMapping("/permits")
    @PreAuthorize("hasAuthority('PM_APPROVE')")
    public ResponseEntity<ApiResponse<PermitView>> issue(@PathVariable UUID projectId, @Valid @RequestBody PermitRequest req) {
        return ok(service.issue(tenant(), projectId, req, TenantContext.getCurrentUserName()));
    }

    @PostMapping("/permits/{permitId}/close")
    @PreAuthorize("hasAuthority('PM_WRITE')")
    public ResponseEntity<ApiResponse<PermitView>> close(@PathVariable UUID projectId, @PathVariable UUID permitId, @Valid @RequestBody(required = false) FinishRequest req) {
        return ok(service.finish(tenant(), projectId, permitId, false, req == null ? null : req.note(), TenantContext.getCurrentUserName()));
    }

    @PostMapping("/permits/{permitId}/cancel")
    @PreAuthorize("hasAuthority('PM_APPROVE')")
    public ResponseEntity<ApiResponse<PermitView>> cancel(@PathVariable UUID projectId, @PathVariable UUID permitId, @Valid @RequestBody(required = false) FinishRequest req) {
        return ok(service.finish(tenant(), projectId, permitId, true, req == null ? null : req.note(), TenantContext.getCurrentUserName()));
    }

    @PostMapping("/inductions")
    @PreAuthorize("hasAuthority('PM_WRITE')")
    public ResponseEntity<ApiResponse<InductionView>> induct(@PathVariable UUID projectId, @Valid @RequestBody InductionRequest req) {
        return ok(service.induct(tenant(), projectId, req, TenantContext.getCurrentUserName()));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success("Success", body)); }
    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
}
