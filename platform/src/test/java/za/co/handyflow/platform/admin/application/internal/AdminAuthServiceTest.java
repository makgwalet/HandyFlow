package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import za.co.handyflow.platform.admin.domain.model.AdminAuditLog;
import za.co.handyflow.platform.admin.domain.model.AdminUser;
import za.co.handyflow.platform.admin.domain.repository.AdminAuditLogRepository;
import za.co.handyflow.platform.admin.domain.repository.AdminImpersonationSessionRepository;
import za.co.handyflow.platform.admin.domain.repository.AdminUserRepository;
import za.co.handyflow.platform.admin.dto.AdminLoginRequest;
import za.co.handyflow.platform.admin.dto.AdminLoginResponse;
import za.co.handyflow.platform.admin.dto.AdminTotpRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.Totp;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AdminAuthServiceTest {

    static final String PASSWORD = "seven yellow bakkies";

    final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    final AdminUserRepository users = mock(AdminUserRepository.class);
    final AdminAuditLogRepository audit = mock(AdminAuditLogRepository.class);
    final AdminLockoutService lockout = mock(AdminLockoutService.class);
    final AdminTokenService tokens = new AdminTokenService(AdminTokenServiceTest.ADMIN_SECRET, AdminTokenServiceTest.COMPANY_SECRET);
    final AdminAuthService service = new AdminAuthService(users, audit, mock(AdminImpersonationSessionRepository.class), encoder,
            mock(JdbcTemplate.class), tokens, lockout);

    AdminUser admin;

    @BeforeEach void anAdminWithTwoFactor() {
        admin = known(AdminUser.create("owner@handyflow.co.za", encoder.encode(PASSWORD), "The Owner", "SUPERADMIN"));
        admin.setupTotp(Totp.newSecret());
        admin.enableTotp();
    }

    private AdminUser known(AdminUser u) {
        when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        when(users.findById(u.getId())).thenReturn(Optional.of(u));
        return u;
    }

    private String code() { return Totp.code(admin.getTotpSecret(), Instant.now()); }
    private String wrongCode() { return code().equals("000000") ? "000001" : "000000"; }
    private String partial() { return tokens.partial(admin.getId()).token(); }
    private AdminLoginResponse login() { return service.login(new AdminLoginRequest(admin.getEmail(), PASSWORD), "ip"); }
    private static String refusal(org.assertj.core.api.ThrowableAssert.ThrowingCallable c) {
        return catchThrowableOfType(c, HandyFlowException.class).getErrorCode();
    }

    @Test void aRightPasswordOnlyEverGivesAPartialTokenAndSaysNothingAboutTheAccount() {
        AdminLoginResponse on = login();
        admin.resetTotp();
        AdminLoginResponse off = login();
        assertThat(on.state()).isEqualTo("TOTP_REQUIRED");
        assertThat(off.state()).isEqualTo("TOTP_SETUP_REQUIRED");
        for (AdminLoginResponse r : new AdminLoginResponse[]{on, off}) {
            assertThat(tokens.read(r.token()).orElseThrow().state()).isEqualTo(AdminTokenService.State.PARTIAL);
            assertThat(r.adminId()).isNull();
            assertThat(r.fullName()).isNull();
            assertThat(r.email()).isNull();
            assertThat(r.role()).isNull();
        }
    }

    @Test void aWrongPasswordIsCounted() {
        assertThat(refusal(() -> service.login(new AdminLoginRequest(admin.getEmail(), "nope"), "ip"))).isEqualTo("INVALID_CREDENTIALS");
        verify(lockout).failed(admin.getId());
    }

    @Test void aDisabledAccountCannotSignInEvenWithTheRightPasswordAndLooksUnknown() {
        admin.deactivate();
        assertThat(refusal(this::login)).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test void aLockedAccountIsRefusedBeforeThePasswordOrTheCodeIsLookedAt() {
        when(lockout.isLocked(admin.getId())).thenReturn(true);
        assertThat(refusal(this::login)).isEqualTo("ACCOUNT_LOCKED");
        assertThat(refusal(() -> service.verifyTotp(new AdminTotpRequest(partial(), code()), "ip"))).isEqualTo("ACCOUNT_LOCKED");
    }

    @Test void theRightCodeFinishesTheSignInAndClearsTheCount() {
        AdminLoginResponse r = service.verifyTotp(new AdminTotpRequest(partial(), code()), "ip");
        assertThat(r.state()).isEqualTo("AUTHENTICATED");
        assertThat(r.authorities()).contains("ADMIN_PRICING_MANAGE");
        assertThat(tokens.read(r.token()).orElseThrow().state()).isEqualTo(AdminTokenService.State.AUTHENTICATED);
        verify(lockout).clear(admin.getId());
    }

    @Test void aWrongCodeIsCountedAndGivesNoToken() {
        assertThat(refusal(() -> service.verifyTotp(new AdminTotpRequest(partial(), wrongCode()), "ip"))).isEqualTo("INVALID_TOTP");
        verify(lockout).failed(admin.getId());
        verify(lockout, never()).clear(any());
    }

    @Test void onlyAPartialTokenCanBeExchanged() {
        for (String t : new String[]{"rubbish", tokens.passwordChange(admin.getId()).token(), tokens.authenticated(admin).token()}) {
            assertThat(refusal(() -> service.verifyTotp(new AdminTotpRequest(t, code()), "ip"))).isEqualTo("INVALID_TOKEN");
        }
    }

    @Test void aSecretThatWasNeverConfirmedCannotFinishASignIn() {
        admin.setupTotp(Totp.newSecret());
        assertThat(refusal(() -> service.verifyTotp(new AdminTotpRequest(partial(), code()), "ip"))).isEqualTo("TOTP_SETUP_REQUIRED");
    }

    @Test void setupAndConfirmAreRefusedWhenTwoFactorIsOn() {
        assertThat(refusal(() -> service.setupTotp(admin.getId()))).isEqualTo("TOTP_ALREADY_ENABLED");
        assertThat(refusal(() -> service.confirmTotpSetup(admin.getId(), code(), "ip"))).isEqualTo("TOTP_ALREADY_ENABLED");
        verify(users, never()).storePendingTotpSecret(any(), any(), any());
    }

    @Test void setupIsRefusedWhenTwoFactorWasSwitchedOnAMomentAgo() {
        admin.resetTotp();
        when(users.storePendingTotpSecret(eq(admin.getId()), any(), any())).thenReturn(0);
        assertThat(refusal(() -> service.setupTotp(admin.getId()))).isEqualTo("TOTP_ALREADY_ENABLED");
    }

    @Test void confirmingNeedsTheRightCodeAndCountsWrongOnes() {
        admin.setupTotp(Totp.newSecret());
        assertThat(refusal(() -> service.confirmTotpSetup(admin.getId(), wrongCode(), "ip"))).isEqualTo("INVALID_TOTP");
        assertThat(admin.isTotpEnabled()).isFalse();
        verify(lockout).failed(admin.getId());
        assertThat(service.confirmTotpSetup(admin.getId(), code(), "ip").state()).isEqualTo("AUTHENTICATED");
        assertThat(admin.isTotpEnabled()).isTrue();
    }

    @Test void aRequiredPasswordChangeStandsBetweenTheCodeAndTheFullToken() {
        admin.requirePasswordChange();
        AdminLoginResponse r = service.verifyTotp(new AdminTotpRequest(partial(), code()), "ip");
        assertThat(r.state()).isEqualTo("PASSWORD_CHANGE_REQUIRED");
        assertThat(tokens.read(r.token()).orElseThrow().state()).isEqualTo(AdminTokenService.State.PASSWORD_CHANGE);

        assertThat(refusal(() -> service.changeRequiredPassword(admin.getId(), "short", "ip"))).isEqualTo("WEAK_PASSWORD");
        assertThat(refusal(() -> service.changeRequiredPassword(admin.getId(), PASSWORD, "ip"))).isEqualTo("WEAK_PASSWORD");
        assertThat(service.changeRequiredPassword(admin.getId(), "nine purple tractors", "ip").state()).isEqualTo("AUTHENTICATED");
        assertThat(encoder.matches("nine purple tractors", admin.getPasswordHash())).isTrue();
        // the same step token cannot be used again
        assertThat(refusal(() -> service.changeRequiredPassword(admin.getId(), "ten orange trailers", "ip"))).isEqualTo("INVALID_TOKEN");
    }

    @Test void aResetNeedsADifferentPlatformOwnerAndIsAudited() {
        AdminUser support = known(AdminUser.create("help@handyflow.co.za", "x", "Helper", "SUPPORT"));
        AdminUser second = known(AdminUser.create("second@handyflow.co.za", "x", "Second Owner", "SUPERADMIN"));
        String why = "Lost phone, said \"please reset\"";
        assertThat(refusal(() -> service.resetTotp(admin.getId(), admin.getId(), why, "ip"))).isEqualTo("SECOND_PERSON_REQUIRED");
        assertThat(refusal(() -> service.resetTotp(support.getId(), admin.getId(), why, "ip"))).isEqualTo("PLATFORM_OWNER_REQUIRED");
        assertThat(admin.isTotpEnabled()).isTrue();
        verifyNoInteractions(audit);

        service.resetTotp(second.getId(), admin.getId(), why, "ip");
        assertThat(admin.isTotpEnabled()).isFalse();
        assertThat(admin.getTotpSecret()).isNull();
        ArgumentCaptor<AdminAuditLog> entry = ArgumentCaptor.forClass(AdminAuditLog.class);
        verify(audit).save(entry.capture());
        assertThat(entry.getValue().getAction()).isEqualTo("ADMIN_TOTP_RESET");
        assertThat(entry.getValue().getAdminUserId()).isEqualTo(second.getId());
        assertThat(entry.getValue().getTargetId()).isEqualTo(admin.getId().toString());
        assertThat(entry.getValue().getDetails()).isEqualTo("{\"reason\":\"Lost phone, said \\\"please reset\\\"\"}");
    }

    @Test void anUnknownAdminInATokenIsRefused() {
        assertThat(refusal(() -> service.setupTotp(UUID.randomUUID()))).isEqualTo("INVALID_TOKEN");
    }
}
