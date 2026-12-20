package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.LeaseLifecycleService;
import za.co.handyflow.platform.property.application.internal.LeaseLifecycleService.LifecycleView;
import za.co.handyflow.platform.property.application.internal.LeaseWorkflowSettings;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Lease lifecycle moves and history (PR-15). Whether a move is allowed is decided by the rules from the user's permissions, not by the URL. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property lease lifecycle")
public class LeaseLifecycleController {

    private final LeaseLifecycleService service;
    private final LeaseWorkflowSettings settings;
    private final FeatureGuard featureGuard;

    public record MoveRequest(String to, String reason, String evidence) {}
    public record WorkflowRequest(boolean enabled) {}

    private static Set<String> perms() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        return a == null ? Set.of() : a.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }
    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping("/leases/{leaseId}/lifecycle")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "Where a lease is in its lifecycle, the moves this user may make, and the history")
    public ResponseEntity<ApiResponse<LifecycleView>> view(@PathVariable UUID leaseId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject(), leaseId, perms(), user())));
    }

    @PostMapping("/leases/{leaseId}/lifecycle")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN','PROPERTY_APPROVE')")
    @Operation(summary = "Move a lease to its next step")
    public ResponseEntity<ApiResponse<LifecycleView>> move(@PathVariable UUID leaseId, @RequestBody MoveRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.move(TenantContext.getTenantIdAsObject(), leaseId, req.to(), req.reason(), req.evidence(), perms(), user())));
    }

    @GetMapping("/lease-workflow")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<WorkflowRequest>> workflow() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(new WorkflowRequest(settings.enabled(TenantContext.getTenantIdAsObject()))));
    }

    @PutMapping("/lease-workflow")
    @PreAuthorize("hasAuthority('PROPERTY_SETUP')")
    @Operation(summary = "Turn the governed lease lifecycle on or off for new leases")
    public ResponseEntity<ApiResponse<WorkflowRequest>> setWorkflow(@RequestBody WorkflowRequest req) {
        featureGuard.requireModule("property");
        settings.set(TenantContext.getTenantIdAsObject(), req.enabled());
        return ResponseEntity.ok(ApiResponse.success(req));
    }
}
