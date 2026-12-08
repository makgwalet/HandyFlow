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
    private final za.co.handyflow.platform.internalaudit.application.internal.FieldworkGate gate;
    private final za.co.handyflow.platform.internalaudit.application.internal.EntityScopeAccess entityScope;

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

    public record GateSettings(boolean requireStarted) {}

    @GetMapping("/fieldwork-gate")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Whether work can only be added to engagements that have started fieldwork")
    public ResponseEntity<ApiResponse<GateSettings>> gateSettings() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(new GateSettings(gate.isOn(TenantContext.getTenantIdAsObject().getValue()))));
    }

    @PutMapping("/fieldwork-gate")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "Turn the gate on or off. When on, workpaper files, sampling plans and findings are refused (409 ENGAGEMENT_NOT_STARTED) on an engagement still in planning. Off by default.")
    public ResponseEntity<ApiResponse<GateSettings>> setGateSettings(@RequestBody GateSettings req) {
        featureGuard.requireModule("internal-audit");
        gate.set(TenantContext.getTenantIdAsObject(), req.requireStarted(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(req));
    }

    public record EntityScopingSettings(boolean entityScoping) {}

    @GetMapping("/entity-scoping")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Whether entity scoping is on: when on, people without cross-entity access see only engagements whose legal entities they are assigned to")
    public ResponseEntity<ApiResponse<EntityScopingSettings>> entityScopingSettings() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(new EntityScopingSettings(entityScope.isOn(TenantContext.getTenantIdAsObject().getValue()))));
    }

    @PutMapping("/entity-scoping")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "Turn entity scoping on or off. Off by default. Engagements with no scope list are never limited by it; see docs 04.")
    public ResponseEntity<ApiResponse<EntityScopingSettings>> setEntityScopingSettings(@RequestBody EntityScopingSettings req) {
        featureGuard.requireModule("internal-audit");
        entityScope.set(TenantContext.getTenantIdAsObject(), req.entityScoping(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(req));
    }
}
