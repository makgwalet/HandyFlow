package za.co.handyflow.platform.identity.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.identity.application.internal.LoginLockoutSettingsService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** The company's own sign-in pause numbers. A company setting: needs the settings right. */
@RestController
@RequestMapping("/api/v1/identity/signin-lockout")
@RequiredArgsConstructor
@Tag(name = "Sign-in pause", description = "A company's own number of wrong passwords and minutes to wait")
public class LoginLockoutSettingsController {

    private final LoginLockoutSettingsService service;

    @GetMapping
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "The numbers that apply to this company, the server's own, and the last changes")
    public ResponseEntity<ApiResponse<LoginLockoutSettingsService.View>> get() {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success("OK", service.view(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Set this company's own numbers (attempts 0 or 3 to 50, minutes 1 to 1440) with a reason")
    public ResponseEntity<ApiResponse<LoginLockoutSettingsService.View>> save(@RequestBody LoginLockoutSettingsService.Request r) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(ApiResponse.success("OK", service.save(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), r)));
    }

    @PostMapping("/use-server-setting")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Drop this company's own numbers and follow the server's setting again, with a reason")
    public ResponseEntity<ApiResponse<LoginLockoutSettingsService.View>> reset(@RequestBody LoginLockoutSettingsService.Reset r) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(ApiResponse.success("OK", service.useServerSetting(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), r)));
    }
}
