package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditAiService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditAiService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/ai")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - AI guardrails", description = "Switch, readiness and access gate for AI assistance. No model is called and no AI feature exists yet.")
public class AuditAiController {
    private final AuditAiService service;
    private final FeatureGuard featureGuard;

    public record SwitchBody(boolean enabled) {}
    public record CheckBody(UUID engagementId, String feature) {}

    private static <T> ResponseEntity<ApiResponse<T>> ok(T t) { return ResponseEntity.ok(ApiResponse.success(t)); }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('AUDIT_AI_MANAGE')")
    @Operation(summary = "Whether AI assistance is on, and the four readiness checks (permissions, engagement scoping, document storage, audit logging)")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        featureGuard.requireModule("internal-audit");
        return ok(service.settings(TenantContext.getTenantIdAsObject()));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('AUDIT_AI_MANAGE')")
    @Operation(summary = "Switch AI assistance on or off. It cannot be switched on while any readiness check is not met.")
    public ResponseEntity<ApiResponse<Settings>> setEnabled(@RequestBody SwitchBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(service.setEnabled(TenantContext.getTenantIdAsObject(), b.enabled(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/check")
    @PreAuthorize("hasAuthority('AUDIT_AI_USE')")
    @Operation(summary = "Would AI assistance be allowed on this engagement for me? Logged either way. Nothing else happens.")
    public ResponseEntity<ApiResponse<Decision>> check(@RequestBody CheckBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(service.check(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), b.engagementId(), b.feature()));
    }

    @GetMapping("/requests")
    @PreAuthorize("hasAuthority('AUDIT_AI_MANAGE')")
    @Operation(summary = "The latest AI requests, allowed and refused (no prompt or answer text is kept)")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> requests(@RequestParam(defaultValue = "50") int limit) {
        featureGuard.requireModule("internal-audit");
        return ok(service.recentRequests(TenantContext.getTenantIdAsObject(), limit));
    }
}
