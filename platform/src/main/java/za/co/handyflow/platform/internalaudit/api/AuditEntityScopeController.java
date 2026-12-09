package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditEntityScopeService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditEntityScopeService.*;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess;
import za.co.handyflow.platform.internalaudit.application.internal.EntityScopeRules.Pick;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Entity scope", description = "Which legal entities and business units a universe item or an engagement covers. Records scope; does not by itself limit access.")
public class AuditEntityScopeController {
    private final AuditEntityScopeService service;
    private final EngagementAccess access;
    private final FeatureGuard featureGuard;

    public record UniverseBody(String mode, List<Pick> lines) {}
    public record ScopeBody(List<Pick> lines) {}
    public record TagBody(UUID legalEntityId, UUID businessUnitId) {}
    private static Pick pick(TagBody b) { return b == null || b.legalEntityId() == null ? null : new Pick(b.legalEntityId(), b.businessUnitId()); }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T t) { return ResponseEntity.ok(ApiResponse.success(t)); }

    @GetMapping("/entity-scope/overview")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "How many universe items are assigned, group-wide or still unassigned, and how many engagements have no scope")
    public ResponseEntity<ApiResponse<Overview>> overview() { featureGuard.requireModule("internal-audit"); return ok(service.overview(TenantContext.getTenantIdAsObject())); }

    @GetMapping("/universe/{id}/entities")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "The legal entities and business units a universe item is linked to")
    public ResponseEntity<ApiResponse<UniverseScope>> universe(@PathVariable UUID id) { featureGuard.requireModule("internal-audit"); return ok(service.universe(TenantContext.getTenantIdAsObject(), id)); }

    @PutMapping("/universe/{id}/entities")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_UNIVERSE_MANAGE')")
    @Operation(summary = "Set the entities of a universe item, or mark it group-wide or unassigned. Replaces the list.")
    public ResponseEntity<ApiResponse<UniverseScope>> setUniverse(@PathVariable UUID id, @RequestBody UniverseBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(service.setUniverse(TenantContext.getTenantIdAsObject(), id, b.mode(), b.lines(), TenantContext.getCurrentUserId()));
    }

    @GetMapping("/engagements/{id}/entities")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "The legal entities and business units in an engagement's scope")
    public ResponseEntity<ApiResponse<EngagementScope>> engagement(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.engagement(TenantContext.getTenantIdAsObject(), id));
    }

    @PutMapping("/engagements/{id}/entities")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Set an engagement's scope. Replaces the list; lines taken out are kept as removed. Refused once the engagement is closed.")
    public ResponseEntity<ApiResponse<EngagementScope>> setEngagement(@PathVariable UUID id, @RequestBody ScopeBody b) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.setEngagement(TenantContext.getTenantIdAsObject(), id, b.lines(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/engagements/{id}/entities/from-universe")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE')")
    @Operation(summary = "Start the scope from the entities of the universe item the engagement audits")
    public ResponseEntity<ApiResponse<EngagementScope>> fromUniverse(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.copyFromUniverse(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId()));
    }

    @GetMapping("/engagements/{id}/entity-tags")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "The workpaper files and findings of an engagement that are tagged with a legal entity or business unit")
    public ResponseEntity<ApiResponse<List<AuditEntityScopeService.Tag>>> tags(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.tags(TenantContext.getTenantIdAsObject(), id));
    }

    @PutMapping("/workpaper-files/{id}/entity")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_WORKPAPER_MANAGE')")
    @Operation(summary = "Tag a workpaper file with a legal entity (and business unit) inside the engagement's scope, or clear the tag by sending no entity")
    public ResponseEntity<ApiResponse<Void>> tagWorkpaper(@PathVariable UUID id, @RequestBody TagBody b) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.WORKPAPER, id);
        service.tagWorkpaper(TenantContext.getTenantIdAsObject(), id, pick(b), TenantContext.getCurrentUserId());
        return ok(null);
    }

    @PutMapping("/findings/{id}/entity")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_FINDING_MANAGE')")
    @Operation(summary = "Tag a finding with a legal entity (and business unit) inside the engagement's scope, or clear the tag by sending no entity")
    public ResponseEntity<ApiResponse<Void>> tagFinding(@PathVariable UUID id, @RequestBody TagBody b) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        service.tagFinding(TenantContext.getTenantIdAsObject(), id, pick(b), TenantContext.getCurrentUserId());
        return ok(null);
    }
}
