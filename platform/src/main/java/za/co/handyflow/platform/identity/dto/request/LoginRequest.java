package za.co.handyflow.platform.identity.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest (
        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        String email,

        @NotBlank(message = "Password is required")
        String password,

        /** Which company, when one address is used in more than one. May be left out otherwise. */
        String tenantSlug,

        /** Code of the authenticator app or a recovery code, for a person with two-step sign-in. */
        String code
){
    public LoginRequest(String email, String password, String tenantSlug) { this(email, password, tenantSlug, null); }
}
