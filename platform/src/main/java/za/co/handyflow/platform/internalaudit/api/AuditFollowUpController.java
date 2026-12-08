package za.co.handyflow.platform.internalaudit.api;

import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditFollowUpService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditFollowUpService.Actor;
import za.co.handyflow.platform.internalaudit.dto.AuditFollowUpDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/follow-ups")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Follow-up audits", description = "Checking what became of the findings of an earlier engagement")
public class AuditFollowUpController {
    private final AuditFollowUpService service;
    private final FeatureGuard featureGuard;
    private final EngagementAccess access;

    private Actor me() { return new Actor(TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()); }
    private <T> ResponseEntity<ApiResponse<T>> ok(T body) { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<Summary>>> list() {
        var visible = access.visibleIds();
        var all = service.list(TenantContext.getTenantIdAsObject());
        return ok(visible == null ? all : all.stream().filter(r -> visible.contains(r.engagementId())).toList());
    }

    @GetMapping("/{engagementId}")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<View>> get(@PathVariable UUID engagementId) { access.require(engagementId); return ok(service.get(TenantContext.getTenantIdAsObject(), engagementId)); }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_ADMIN','AUDIT_FOLLOWUP_MANAGE')")
    public ResponseEntity<ApiResponse<View>> start(@RequestBody StartRequest req) {
        access.require(req.engagementId());
        return ok(service.start(TenantContext.getTenantIdAsObject(), me(), req.engagementId(), req.priorEngagementId()));
    }

    @PutMapping("/{engagementId}/findings/{findingId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_ADMIN','AUDIT_FOLLOWUP_MANAGE')")
    public ResponseEntity<ApiResponse<View>> assess(@PathVariable UUID engagementId, @PathVariable UUID findingId, @RequestBody AssessRequest req) { access.require(engagementId);
        return ok(service.assess(TenantContext.getTenantIdAsObject(), me(), engagementId, findingId, req.outcome(), req.note()));
    }
}
