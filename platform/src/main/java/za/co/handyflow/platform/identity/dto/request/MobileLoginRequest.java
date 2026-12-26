package za.co.handyflow.platform.identity.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Sign-in from a native app. Same credentials as the web login, plus the phone's own install id. */
public record MobileLoginRequest(
        @NotBlank(message = "Email is required") @Email(message = "Invalid email format") String email,
        @NotBlank(message = "Password is required") String password,
        /** Only needed when the address is used in more than one company. */
        String tenantSlug,
        @Size(max = 100) String deviceId,
        /** Code of the authenticator app or a recovery code. The answer MFA_REQUIRED asks for it. */
        @Size(max = 20) String code
) {
    public MobileLoginRequest(String email, String password, String tenantSlug, String deviceId) { this(email, password, tenantSlug, deviceId, null); }
}
