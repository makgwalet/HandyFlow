package za.co.handyflow.platform.internalaudit.api;

import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.ActionExtensionService;
import za.co.handyflow.platform.internalaudit.application.internal.ActionExtensionService.Extension;
import za.co.handyflow.platform.internalaudit.dto.ActionPlanDtos.DecisionRequest;
import za.co.handyflow.platform.internalaudit.dto.ActionPlanDtos.ExtensionRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Action extensions", description = "Asking to move an action's due date, and approving or rejecting it")
public class AuditActionExtensionController {
    private final ActionExtensionService service;
    private final FeatureGuard featureGuard;
    private final EngagementAccess access;

    private static boolean has(Authentication auth, String... names) {
        return auth.getAuthorities().stream().anyMatch(a -> java.util.Arrays.asList(names).contains(a.getAuthority()));
    }

    @GetMapping("/action-plans/{id}/extensions")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Extension requests for an action, newest first")
    public ResponseEntity<ApiResponse<List<Extension>>> forAction(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.ACTION_PLAN, id);
        return ResponseEntity.ok(ApiResponse.success(service.forAction(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/action-plans/{id}/extensions")
    @PreAuthorize("hasAnyAuthority('AUDIT_READ','AUDIT_MANAGE','AUDIT_ACTION_MANAGE')")
    @Operation(summary = "Ask to move an action's due date. The action's owner or an audit manager. One request at a time.")
    public ResponseEntity<ApiResponse<Extension>> request(@PathVariable UUID id, @Valid @RequestBody ExtensionRequest req, Authentication auth) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.ACTION_PLAN, id);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(service.request(TenantContext.getTenantIdAsObject(), id,
                req.requestedDueDate(), req.reason(), TenantContext.getCurrentUserId(), has(auth, "AUDIT_MANAGE", "AUDIT_ADMIN", "AUDIT_ACTION_MANAGE"))));
    }

    @GetMapping("/action-plan-extensions/pending")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Extension requests waiting for a decision, oldest first")
    public ResponseEntity<ApiResponse<List<Extension>>> pending() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.pending(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/action-plan-extensions/{id}/approve")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_ACTION_MANAGE')")
    @Operation(summary = "Approve an extension. Not the requester or the action's owner (an administrator can with a reason); from the third extension only an audit administrator.")
    public ResponseEntity<ApiResponse<Extension>> approve(@PathVariable UUID id, @Valid @RequestBody(required = false) DecisionRequest req, Authentication auth) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.EXTENSION, id);
        return ResponseEntity.ok(ApiResponse.success(service.approve(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.note(),
                TenantContext.getCurrentUserId(), has(auth, "AUDIT_ADMIN", "AUDIT_HEAD_APPROVE"))));
    }

    @PostMapping("/action-plan-extensions/{id}/reject")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_ACTION_MANAGE')")
    public ResponseEntity<ApiResponse<Extension>> reject(@PathVariable UUID id, @Valid @RequestBody DecisionRequest req) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.EXTENSION, id);
        return ResponseEntity.ok(ApiResponse.success(service.reject(TenantContext.getTenantIdAsObject(), id, req.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/action-plan-extensions/{id}/withdraw")
    @PreAuthorize("hasAnyAuthority('AUDIT_READ','AUDIT_MANAGE','AUDIT_ACTION_MANAGE')")
    public ResponseEntity<ApiResponse<Extension>> withdraw(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.EXTENSION, id);
        return ResponseEntity.ok(ApiResponse.success(service.withdraw(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
