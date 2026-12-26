package za.co.handyflow.platform.identity.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import za.co.handyflow.platform.identity.domain.model.PasswordResetToken;
import za.co.handyflow.platform.identity.domain.model.RefreshToken;
import za.co.handyflow.platform.identity.domain.model.User;
import za.co.handyflow.platform.identity.domain.repository.*;
import za.co.handyflow.platform.identity.dto.request.ResetPasswordRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.JwtService;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** H9: a reset ends every session, and a device that was signed out does not take the remaining session down with it. */
class SessionEndingTest {

    final RefreshTokenSecuritySweep sweep = mock(RefreshTokenSecuritySweep.class);
    final UserRepository users = mock(UserRepository.class);
    final UUID tenant = UUID.randomUUID();

    @Test @DisplayName("A password reset ends every session of that person")
    void resetEndsAllSessions() {
        PasswordResetTokenRepository tokens = mock(PasswordResetTokenRepository.class);
        User user = User.create(TenantId.of(tenant), "a@zeta.co.za", "old", "A", "B");
        PasswordResetToken token = PasswordResetToken.create(user.getId(), tenant);
        when(tokens.findByToken("t")).thenReturn(Optional.of(token));
        when(users.findByIdAndTenantId(user.getId(), TenantId.of(tenant))).thenReturn(Optional.of(user));
        new PasswordResetService(mock(TenantRepository.class), users, tokens, mock(PasswordEncoder.class), mock(EmailService.class), sweep)
                .resetPassword(new ResetPasswordRequest("t", "a new password"));
        verify(sweep).revokeAllActiveSessionsForUser(user.getId());
    }

    private String refreshWith(RefreshToken token) {
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
        when(repo.findByTokenHash(any())).thenReturn(Optional.of(token));
        RefreshTokenService service = new RefreshTokenService(repo, users, mock(JwtService.class), sweep, mock(TokenPermissions.class));
        return catchThrowableOfType(() -> service.refresh("raw", null, null, null), HandyFlowException.class).getErrorCode();
    }

    private RefreshToken token() { return RefreshToken.create(UUID.randomUUID(), tenant, "h", null, null, null, 60_000); }

    @Test @DisplayName("A signed-out device is only told to sign in again")
    void signedOutIsNotTheft() {
        RefreshToken t = token();
        t.revoke();
        assertThat(refreshWith(t)).isEqualTo("SESSION_ENDED");
        verifyNoInteractions(sweep);
    }

    @Test @DisplayName("A token that was already swapped for a newer one still counts as theft")
    void rotatedTokenIsTheft() {
        RefreshToken t = token();
        t.revoke("newer");
        assertThat(refreshWith(t)).isEqualTo("REFRESH_TOKEN_REUSE_DETECTED");
        verify(sweep).revokeAllActiveSessionsForUser(t.getUserId());
    }
}
