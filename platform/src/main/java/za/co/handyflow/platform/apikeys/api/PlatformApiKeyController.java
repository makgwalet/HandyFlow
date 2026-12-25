package za.co.handyflow.platform.apikeys.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.apikeys.application.internal.PlatformApiKeyAuthService;
import za.co.handyflow.platform.apikeys.application.internal.PlatformApiKeyService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Integration API keys for a company. Needs PLATFORM_API_KEYS_MANAGE (approving needs PLATFORM_API_KEYS_APPROVE). The secret is in the response of
 * create and rotate only, once, and the response is never cached. Part 2 (1007): a key can call only the routes registered for its integration, and only
 * when handyflow.api-keys.enabled is on (off by default); /{id}/access lists its recent calls.
 */
@RestController
@RequestMapping("/api/v1/platform/api-keys")
@RequiredArgsConstructor
@Tag(name = "Platform API keys", description = "Create, approve, rotate and revoke integration keys")
public class PlatformApiKeyController {

    private static final String MANAGE = "hasAuthority('PLATFORM_API_KEYS_MANAGE')";
    private static final String APPROVE = "hasAuthority('PLATFORM_API_KEYS_APPROVE')";

    private final PlatformApiKeyService service;
    private final PlatformApiKeyAuthService access;

    public record CreateBody(String name, String integration, String environment, List<String> permissions, Instant expiresAt) {}
    public record RotateBody(Boolean revokeOld, String reason) {}
    public record RevokeBody(String reason) {}

    private static Set<String> held(Authentication a) {
        return a == null ? Set.of() : a.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }

    private static <T> ResponseEntity<ApiResponse<T>> noStore(String message, T body) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(message, body));
    }

    @GetMapping
    @PreAuthorize(MANAGE)
    @Operation(summary = "This company's API keys: name, prefix id, permissions, status, expiry, last use. Never a secret")
    public ResponseEntity<ApiResponse<List<PlatformApiKeyService.KeyView>>> list() {
        return noStore("OK", service.list(TenantContext.getTenantIdAsObject()));
    }

    @GetMapping("/permissions")
    @PreAuthorize(MANAGE)
    @Operation(summary = "The permissions you hold that a key could be given (never a key-management right), and whether each makes the key sensitive")
    public ResponseEntity<ApiResponse<List<PlatformApiKeyService.Grantable>>> grantable(Authentication auth) {
        return noStore("OK", service.grantable(held(auth)));
    }

    @GetMapping("/{id}/history")
    @PreAuthorize(MANAGE)
    @Operation(summary = "What happened to one key: created, approved, rotated, revoked, and by whom")
    public ResponseEntity<ApiResponse<List<PlatformApiKeyService.EventView>>> history(@PathVariable UUID id) {
        return noStore("OK", service.history(TenantContext.getTenantIdAsObject(), id));
    }

    @GetMapping("/{id}/access")
    @PreAuthorize(MANAGE)
    @Operation(summary = "The most recent calls made with one key: when, method, path (no query string), whether it was let in or why not. Never a secret. Newest first, up to 200")
    public ResponseEntity<ApiResponse<List<PlatformApiKeyAuthService.AccessView>>> access(@PathVariable UUID id, @RequestParam(defaultValue = "100") int limit) {
        service.get(TenantContext.getTenantIdAsObject(), id);
        return noStore("OK", access.recent(TenantContext.getTenantIdAsObject(), id, Math.min(limit, 200)));
    }

    @PostMapping
    @PreAuthorize(MANAGE)
    @Operation(summary = "Create a key. The secret is returned once. Explicit permissions only, each one you hold yourself; a key with sensitive, financial or administrator permissions must expire and waits for a second person to approve")
    public ResponseEntity<ApiResponse<PlatformApiKeyService.Created>> create(@RequestBody CreateBody b, Authentication auth) {
        return noStore("Key created. Copy the secret now: it is not shown again.", service.create(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), held(auth),
                new PlatformApiKeyService.Request(b.name(), b.integration(), b.environment(), b.permissions(), b.expiresAt())));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize(APPROVE)
    @Operation(summary = "Approve a high-risk key. Not the person who created it")
    public ResponseEntity<ApiResponse<PlatformApiKeyService.KeyView>> approve(@PathVariable UUID id) {
        return noStore("Approved", service.approve(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{id}/rotate")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Make a replacement key with the same permissions (secret returned once). The old key keeps working until revoked, or set revokeOld with a reason")
    public ResponseEntity<ApiResponse<PlatformApiKeyService.Created>> rotate(@PathVariable UUID id, @RequestBody(required = false) RotateBody b, Authentication auth) {
        boolean revokeOld = b != null && Boolean.TRUE.equals(b.revokeOld());
        return noStore("Key rotated. Copy the new secret now: it is not shown again.", service.rotate(TenantContext.getTenantIdAsObject(), id,
                TenantContext.getCurrentUserId(), held(auth), revokeOld, b == null ? null : b.reason()));
    }

    @PostMapping("/{id}/revoke")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Revoke a key for good, with a reason")
    public ResponseEntity<ApiResponse<PlatformApiKeyService.KeyView>> revoke(@PathVariable UUID id, @RequestBody RevokeBody b) {
        return noStore("Revoked", service.revoke(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), b == null ? null : b.reason()));
    }
}
