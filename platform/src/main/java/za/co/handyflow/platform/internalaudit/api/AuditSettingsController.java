package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditSettings.Settings;
import za.co.handyflow.platform.internalaudit.application.internal.AuditSettings.Values;
import za.co.handyflow.platform.internalaudit.application.internal.AuditSettingsService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@RestController
@RequestMapping("/api/v1/internal-audit/settings")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Settings", description = "The rules internal audit runs by: risk score bands and reminder timing")
public class AuditSettingsController {
    private final AuditSettingsService service;
    private final FeatureGuard featureGuard;
    private final za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess access;

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Risk score bands, reminder timing and engagement roles")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject().getValue())));
    }

    @PutMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "Change the company's risk score bands and reminder timing. New assessments use the new bands; existing ones keep their level.")
    public ResponseEntity<ApiResponse<Settings>> update(@RequestBody Values values) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.update(TenantContext.getTenantIdAsObject(), values, TenantContext.getCurrentUserId())));
    }

    @DeleteMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "Go back to the standard rules")
    public ResponseEntity<ApiResponse<Settings>> reset() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.reset(TenantContext.getTenantIdAsObject())));
    }

    public record AccessSettings(boolean engagementScoping) {}

    @GetMapping("/access")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Whether engagement scoping is on: when on, people without head-of-audit access see only engagements they are assigned to or created")
    public ResponseEntity<ApiResponse<AccessSettings>> accessSettings() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(new AccessSettings(access.isOn(TenantContext.getTenantIdAsObject().getValue()))));
    }

    @PutMapping("/access")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "Turn engagement scoping on or off. Covers the engagement list and every route under an engagement; see docs 04.")
    public ResponseEntity<ApiResponse<AccessSettings>> setAccessSettings(@RequestBody AccessSettings req) {
        featureGuard.requireModule("internal-audit");
        access.set(TenantContext.getTenantIdAsObject(), req.engagementScoping(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(req));
    }
}
