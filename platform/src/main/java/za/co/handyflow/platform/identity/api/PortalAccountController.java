package za.co.handyflow.platform.identity.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.identity.application.internal.PortalAccountService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalDoor;

import java.util.UUID;

/**
 * Forgotten and changed passwords of portal logins, for every client portal. The path lies under /api/v1/portal/**, which is public in
 * SecurityConfig; the password change asks for the portal token itself. Rate limited in RateLimitFilter.
 */
@RestController
@RequestMapping("/api/v1/portal/account/{door}")
@RequiredArgsConstructor
@Tag(name = "Portal login", description = "Password reset and change for client, supplier, employee and other portals")
public class PortalAccountController {

    private final PortalAccountService service;

    /** 72 bytes is the most that the password hash takes. */
    public record ForgotRequest(@NotBlank @Size(max = 255) String email) {}
    public record ResetRequest(@NotBlank @Size(max = 200) String token, @NotBlank @Size(max = 72) String newPassword) {}
    public record ChangeRequest(@NotBlank @Size(max = 200) String currentPassword, @NotBlank @Size(max = 72) String newPassword) {}
    public record NewToken(String token) {}

    @PostMapping("/forgot-password")
    @Operation(summary = "Email a link to choose a new password. The answer is the same for an unknown email.")
    public ResponseEntity<ApiResponse<Void>> forgot(@PathVariable String door, @Valid @RequestBody ForgotRequest req) {
        service.forgotPassword(find(door), req.email());
        return ResponseEntity.ok(ApiResponse.success("If that email has a portal login, a link is on its way", null));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Choose a new password with the emailed link. Ends every sign-in made with the old password.")
    public ResponseEntity<ApiResponse<Void>> reset(@PathVariable String door, @Valid @RequestBody ResetRequest req) {
        service.resetPassword(find(door), req.token(), req.newPassword());
        return ResponseEntity.ok(ApiResponse.success("Password changed", null));
    }

    @PostMapping("/change-password")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    @Operation(summary = "Change my own password. Ends my other sign-ins and answers with a new token for this one.")
    public ResponseEntity<ApiResponse<NewToken>> change(@PathVariable String door, @Valid @RequestBody ChangeRequest req) {
        UUID me = UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
        return ResponseEntity.ok(ApiResponse.success("Password changed", new NewToken(service.changePassword(me, find(door), req.currentPassword(), req.newPassword()))));
    }

    private static PortalDoor find(String key) {
        return PortalDoor.of(key).orElseThrow(() -> new HandyFlowException("There is no such portal", HttpStatus.NOT_FOUND, "UNKNOWN_PORTAL"));
    }
}
