package za.co.handyflow.platform.insurance.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurance.application.internal.InsPostingService;
import za.co.handyflow.platform.insurance.application.internal.InsSettingsService;
import za.co.handyflow.platform.insurance.application.internal.InsSettingsService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Insurance settings and per-user limits. Insurance administrators only. */
@RestController
@RequestMapping("/api/v1/insurance/settings")
@RequiredArgsConstructor
@Tag(name = "Insurance", description = "Insurance settings and access")
public class InsSettingsController {

    private final InsSettingsService service;
    private final InsPostingService posting;
    private final FeatureGuard featureGuard;
    private final za.co.handyflow.platform.insurance.application.internal.InsEntityService entityService;

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<Settings>> get() {
        featureGuard.requireModule("insurance");
        return ok(service.get(TenantContext.getTenantIdAsObject()));
    }

    @PutMapping
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<Settings>> save(@RequestBody SettingsRequest req) {
        featureGuard.requireModule("insurance");
        return ok(service.save(TenantContext.getTenantIdAsObject(), req));
    }

    @GetMapping("/accounts")
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<InsPostingService.Options>> accounts() {
        featureGuard.requireModule("insurance");
        return ok(posting.options(TenantContext.getTenantIdAsObject()));
    }

    @PutMapping("/accounts")
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<InsPostingService.Config>> saveAccounts(@RequestBody InsPostingService.ConfigRequest req) {
        featureGuard.requireModule("insurance");
        return ok(posting.save(TenantContext.getTenantIdAsObject(), req));
    }

    @GetMapping("/users")
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<List<UserRow>>> users() {
        featureGuard.requireModule("insurance");
        return ok(service.users(TenantContext.getTenantIdAsObject()));
    }

    public record ScopeRequest(List<String> lines) {}

    public record EntityScopeRequest(List<UUID> entityIds) {}

    @PutMapping("/users/{userId}/entities")
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<List<UUID>>> setEntities(@PathVariable UUID userId, @RequestBody EntityScopeRequest req) {
        featureGuard.requireModule("insurance");
        return ok(entityService.setScope(TenantContext.getTenantIdAsObject(), userId, req.entityIds()));
    }

    @PutMapping("/users/{userId}/scope")
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<List<String>>> setScope(@PathVariable UUID userId, @RequestBody ScopeRequest req) {
        featureGuard.requireModule("insurance");
        return ok(service.setScope(TenantContext.getTenantIdAsObject(), userId, req.lines()));
    }
}
