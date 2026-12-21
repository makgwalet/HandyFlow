package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import za.co.handyflow.platform.complianceservices.domain.model.CompliancePortalGrant;
import za.co.handyflow.platform.complianceservices.domain.repository.CompliancePortalGrantRepository;
import za.co.handyflow.platform.complianceservices.dto.PortalDtos.AuthResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class CompliancePortalAuthServiceTest {

    @Mock PortalUserRepository portalUsers;
    @Mock CompliancePortalGrantRepository grants;
    @Mock PasswordEncoder encoder;
    @Mock PortalJwtService jwt;
    @Mock za.co.handyflow.platform.shared.PortalPasswordResetService resets;
    @Mock za.co.handyflow.platform.shared.EmailService emailService;
    @Mock CsClientMailer mailer;

    private CompliancePortalAuthService service;
    private CompliancePortalGrant grant;

    @BeforeEach
    void setUp() {
        service = new CompliancePortalAuthService(portalUsers, grants, encoder, jwt, resets, emailService, mailer);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "frontendUrl", "https://app.test");
        grant = CompliancePortalGrant.invite(UUID.randomUUID(), UUID.randomUUID(), "jo@acme.co.za", UUID.randomUUID(), Instant.now());
        lenient().when(grants.findByInviteToken(grant.getInviteToken())).thenReturn(Optional.of(grant));
        lenient().when(encoder.encode(any())).thenReturn("hash");
        lenient().when(portalUsers.save(any(PortalUser.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(jwt.generateToken(any(), any())).thenReturn("jwt");
    }

    @Test
    @DisplayName("A new person registers through the invite and the grant becomes active")
    void registers() {
        lenient().when(portalUsers.findByEmail("jo@acme.co.za")).thenReturn(Optional.empty());
        AuthResponse r = service.register(grant.getInviteToken(), "a-long-password", " Jo Smith ");
        assertThat(r.token()).isEqualTo("jwt");
        assertThat(r.fullName()).isEqualTo("Jo Smith");
        assertThat(grant.isActive()).isTrue();
    }

    @Test
    @DisplayName("A person who already has a login must give their existing password")
    void existingNeedsPassword() {
        PortalUser existing = PortalUser.create("jo@acme.co.za", "hash", "Jo");
        lenient().when(portalUsers.findByEmail("jo@acme.co.za")).thenReturn(Optional.of(existing));
        lenient().when(encoder.matches("wrong", "hash")).thenReturn(false);
        assertThatThrownBy(() -> service.register(grant.getInviteToken(), "wrong", "Jo")).isInstanceOf(HandyFlowException.class).hasMessageContaining("existing password");
        assertThat(grant.isActive()).isFalse();
        verify(grants, never()).save(any());
    }

    @Test
    @DisplayName("An unknown or used invite is refused")
    void badInvite() {
        lenient().when(grants.findByInviteToken("nope")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.register("nope", "a-long-password", "Jo")).isInstanceOf(HandyFlowException.class).hasMessageContaining("invalid");
    }

    @Test
    @DisplayName("A wrong password or a disabled account cannot sign in")
    void login() {
        PortalUser u = PortalUser.create("jo@acme.co.za", "hash", "Jo");
        lenient().when(portalUsers.findByEmail("jo@acme.co.za")).thenReturn(Optional.of(u));
        lenient().when(encoder.matches("wrong", "hash")).thenReturn(false);
        lenient().when(encoder.matches("right-password", "hash")).thenReturn(true);
        assertThatThrownBy(() -> service.login("jo@acme.co.za", "wrong")).isInstanceOf(HandyFlowException.class);
        assertThat(service.login(" JO@acme.co.za ", "right-password").token()).isEqualTo("jwt");
        u.deactivate();
        assertThatThrownBy(() -> service.login("jo@acme.co.za", "right-password")).isInstanceOf(HandyFlowException.class).hasMessageContaining("disabled");
    }

    @Test
    void forgotPasswordForAnUnknownEmailQuietlyDoesNothing() {
        lenient().when(portalUsers.findByEmail("nobody@acme.co.za")).thenReturn(Optional.empty());
        service.requestPasswordReset("Nobody@Acme.co.za");
        verify(resets, never()).issue(any());
        verify(mailer, never()).send(any(), any(), any(), any());
        verify(emailService, never()).send(any(), any(), any());
    }

    @Test
    void forgotPasswordSendsABrandedLinkToSomeoneWithALivePracticeLink() {
        PortalUser user = PortalUser.create("jo@acme.co.za", "hash", "Jo Dube");
        za.co.handyflow.platform.shared.TenantId tenant = za.co.handyflow.platform.shared.TenantId.generate();
        CompliancePortalGrant live = CompliancePortalGrant.invite(tenant.getValue(), UUID.randomUUID(), "jo@acme.co.za", UUID.randomUUID(), Instant.now());
        lenient().when(portalUsers.findByEmail("jo@acme.co.za")).thenReturn(Optional.of(user));
        lenient().when(grants.findActiveForUser(user.getId())).thenReturn(java.util.List.of(live));
        lenient().when(resets.issue(user.getId())).thenReturn("tok123");
        lenient().when(mailer.practiceName(tenant)).thenReturn("Dube Accounting");
        lenient().when(mailer.send(any(), any(), any(), any())).thenReturn(true);
        service.requestPasswordReset(" Jo@Acme.co.za ");
        verify(mailer).send(org.mockito.ArgumentMatchers.eq(tenant), org.mockito.ArgumentMatchers.eq("jo@acme.co.za"),
                org.mockito.ArgumentMatchers.contains("Dube Accounting"), any());
        verify(emailService, never()).send(any(), any(), any());
    }

    @Test
    void forgotPasswordFallsBackToThePlainEmailWhenTheBrandedOneCannotBeQueued() {
        PortalUser user = PortalUser.create("jo@acme.co.za", "hash", "Jo Dube");
        za.co.handyflow.platform.shared.TenantId tenant = za.co.handyflow.platform.shared.TenantId.generate();
        CompliancePortalGrant live = CompliancePortalGrant.invite(tenant.getValue(), UUID.randomUUID(), "jo@acme.co.za", UUID.randomUUID(), Instant.now());
        lenient().when(portalUsers.findByEmail("jo@acme.co.za")).thenReturn(Optional.of(user));
        lenient().when(grants.findActiveForUser(user.getId())).thenReturn(java.util.List.of(live));
        lenient().when(resets.issue(user.getId())).thenReturn("tok123");
        lenient().when(mailer.send(any(), any(), any(), any())).thenReturn(false);
        service.requestPasswordReset("jo@acme.co.za");
        verify(emailService).send(org.mockito.ArgumentMatchers.eq("jo@acme.co.za"), any(), any());
    }
}
