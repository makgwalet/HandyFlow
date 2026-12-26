package za.co.handyflow.platform.admin.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One step of an admin sign-in. Until two-factor has succeeded only token, state and expiresAt are filled: nothing says who the account belongs to.
 * state: TOTP_SETUP_REQUIRED | TOTP_REQUIRED (token is PARTIAL), PASSWORD_CHANGE_REQUIRED (token only changes the password), AUTHENTICATED.
 */
public record AdminLoginResponse(
        String  token,
        UUID    adminId,
        String  email,
        String  fullName,
        String  role,
        String  state,
        Instant expiresAt,
        List<String> authorities    // what the portal may show; the server checks every call itself
) {
    public static AdminLoginResponse step(String token, String state, Instant expiresAt) {
        return new AdminLoginResponse(token, null, null, null, null, state, expiresAt, null);
    }
}
