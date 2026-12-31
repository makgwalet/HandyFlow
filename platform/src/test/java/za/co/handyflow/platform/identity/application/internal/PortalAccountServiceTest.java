package za.co.handyflow.platform.identity.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalDoor;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalPasswordResetService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PortalAccountServiceTest {

    @Mock PortalUserRepository users;
    @Mock PortalPasswordResetService resets;
    @Mock PortalJwtService jwt;
    @Mock PasswordEncoder encoder;
    @Mock EmailService email;
    private PortalAccountService service;
    private final PortalUser sam = PortalUser.create("sam@acme.test", "old", "Sam <b>Dube</b>");

    @BeforeEach
    void setUp() {
        service = new PortalAccountService(users, resets, jwt, encoder, email);
        ReflectionTestUtils.setField(service, "frontendUrl", "https://app.test");
    }

    @Test
    void theLinkLeadsBackToThePortalItWasAskedFrom() {
        when(users.findByEmail("sam@acme.test")).thenReturn(Optional.of(sam));
        when(resets.issue(sam.getId())).thenReturn("tok");
        service.forgotPassword(PortalDoor.WAREHOUSING, " Sam@Acme.test ");
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(email).send(eq("sam@acme.test"), contains("Warehousing client portal"), html.capture());
        assertThat(html.getValue()).contains("https://app.test/portal-login/warehousing/reset-password?token=tok").doesNotContain("<b>Dube");
    }

    @Test
    void anUnknownOrSwitchedOffLoginIsNotToldApart() {
        when(users.findByEmail("ghost@acme.test")).thenReturn(Optional.empty());
        service.forgotPassword(PortalDoor.FUEL, "ghost@acme.test");
        sam.deactivate();
        when(users.findByEmail("sam@acme.test")).thenReturn(Optional.of(sam));
        service.forgotPassword(PortalDoor.FUEL, "sam@acme.test");
        verifyNoInteractions(email, resets);
    }

    @Test
    void eachPortalKeepsItsOwnShortestPassword() {
        assertThatThrownBy(() -> service.resetPassword(PortalDoor.SUPPLIER, "tok", "nine-char")).hasMessageContaining("at least 10");
        verify(resets, never()).reset(any(), any());
        service.resetPassword(PortalDoor.LEGAL, "tok", "nine-char");
        verify(resets).reset("tok", "nine-char");
    }

    @Test
    void changingThePasswordNeedsTheCurrentOneAndGivesANewToken() {
        UUID me = sam.getId();
        when(users.findById(me)).thenReturn(Optional.of(sam));
        when(encoder.matches("guess", "old")).thenReturn(false);
        assertThatThrownBy(() -> service.changePassword(me, PortalDoor.LEGAL, "guess", "brand-new-one"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("WRONG_PASSWORD"));
        when(encoder.matches("current", "old")).thenReturn(true);
        assertThatThrownBy(() -> service.changePassword(me, PortalDoor.LEGAL, "current", "current"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("WEAK_PASSWORD"));
        when(encoder.matches("brand-new-one", "old")).thenReturn(false);
        when(encoder.encode("brand-new-one")).thenReturn("new");
        when(jwt.generateToken(me, "sam@acme.test")).thenReturn("fresh");
        assertThat(service.changePassword(me, PortalDoor.LEGAL, "current", "brand-new-one")).isEqualTo("fresh");
        assertThat(sam.getPasswordHash()).isEqualTo("new");
        assertThat(sam.getPasswordChangedAt()).isNotNull();
    }
}
