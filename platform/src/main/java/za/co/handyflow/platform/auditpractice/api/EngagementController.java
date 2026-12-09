package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.EngagementService;
import za.co.handyflow.platform.auditpractice.application.internal.EngagementService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** A firm's engagements: acceptance, team, independence and lifecycle. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Engagements")
public class EngagementController {

    public record DecisionBody(boolean approve, String note) {}
    public record TeamBody(UUID memberId, String teamRole) {}
    public record DeclareBody(String status, String threatDescription) {}
    public record ResolveBody(String resolution, String safeguards) {}
    public record StatusBody(String to, String note) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final EngagementService service;
    private final za.co.handyflow.platform.auditpractice.application.internal.RollForwardService rollForward;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("externalaudit");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Summary>>> list() { return ok(service.list(tenant())); }

    @GetMapping("/{id}") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Detail>> detail(@PathVariable UUID id) { return ok(service.detail(tenant(), id)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> create(@RequestBody Create c) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Engagement added", service.create(tenant(), c, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/acceptance") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> submit(@PathVariable UUID id, @RequestBody AcceptanceRequest a) {
        return ok(service.submitAcceptance(tenant(), id, a, TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{id}/acceptance/decision") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> decide(@PathVariable UUID id, @RequestBody DecisionBody b) {
        return ok(service.decideAcceptance(tenant(), id, b.approve(), b.note(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{id}/team") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> addTeam(@PathVariable UUID id, @RequestBody TeamBody b) {
        return ok(service.addTeamMember(tenant(), id, b.memberId(), b.teamRole(), TenantContext.getCurrentUserId()));
    }

    @DeleteMapping("/{id}/team/{teamId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> removeTeam(@PathVariable UUID id, @PathVariable UUID teamId) {
        return ok(service.removeTeamMember(tenant(), id, teamId));
    }

    /** Anyone on the team may declare for themselves, so reading is enough. */
    @PostMapping("/{id}/independence") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Detail>> declare(@PathVariable UUID id, @RequestBody DeclareBody b) {
        return ok(service.declareIndependence(tenant(), id, b.status(), b.threatDescription(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{id}/team/{teamId}/independence-resolution") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> resolve(@PathVariable UUID id, @PathVariable UUID teamId, @RequestBody ResolveBody b) {
        return ok(service.resolveIndependence(tenant(), id, teamId, b.resolution(), b.safeguards(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{id}/roll-forward") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.auditpractice.application.internal.RollForwardService.Result>> roll(
            @PathVariable UUID id, @RequestBody za.co.handyflow.platform.auditpractice.application.internal.RollForwardService.Request r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Rolled forward", rollForward.roll(tenant(), id, r, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/status") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> status(@PathVariable UUID id, @RequestBody StatusBody b) {
        return ok(service.changeStatus(tenant(), id, b.to(), b.note(), TenantContext.getCurrentUserId()));
    }
}
