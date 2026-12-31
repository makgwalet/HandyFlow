package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Signing in and taking up an invitation, the same for every client portal. */
class PortalAccountsTest {

    private final Map<String, PortalUser> stored = new HashMap<>();
    private final PortalUserRepository users = (PortalUserRepository) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{PortalUserRepository.class}, (p, m, a) -> switch (m.getName()) {
                case "findByEmail" -> Optional.ofNullable(stored.get((String) a[0]));
                case "save" -> { stored.put(((PortalUser) a[0]).getEmail(), (PortalUser) a[0]); yield a[0]; }
                default -> throw new UnsupportedOperationException(m.getName());
            });
    private final PasswordEncoder encoder = new PasswordEncoder() {
        @Override public String encode(CharSequence raw) { return "h:" + raw; }
        @Override public boolean matches(CharSequence raw, String hash) { return hash.equals("h:" + raw); }
    };

    private PortalUser given(String email, String password) {
        return users.save(PortalUser.create(email, encoder.encode(password), "Sam Dube"));
    }

    private static void refused(Runnable work, HttpStatus status, String code) {
        HandyFlowException e = assertThrows(HandyFlowException.class, work::run);
        assertThat(e.getStatus()).isEqualTo(status);
        assertThat(e.getErrorCode()).isEqualTo(code);
    }

    @Test
    void anUnknownEmailAndAWrongPasswordGetTheSameAnswer() {
        given("sam@acme.test", "right-password");
        assertThat(PortalAccounts.signIn(users, encoder, " Sam@Acme.test ", "right-password").getEmail()).isEqualTo("sam@acme.test");
        refused(() -> PortalAccounts.signIn(users, encoder, "sam@acme.test", "wrong"), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        refused(() -> PortalAccounts.signIn(users, encoder, "ghost@acme.test", "wrong"), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        refused(() -> PortalAccounts.signIn(users, encoder, null, null), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
    }

    @Test
    void onlySomeoneWithThePasswordLearnsThatALoginIsSwitchedOff() {
        given("sam@acme.test", "right-password").deactivate();
        refused(() -> PortalAccounts.signIn(users, encoder, "sam@acme.test", "wrong"), HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        refused(() -> PortalAccounts.signIn(users, encoder, "sam@acme.test", "right-password"), HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED");
        refused(() -> PortalAccounts.forInvite(users, encoder, "sam@acme.test", "right-password", "Sam"), HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED");
    }

    @Test
    void anInviteForSomeoneNewMakesTheirLogin() {
        refused(() -> PortalAccounts.forInvite(users, encoder, "new@acme.test", "short", "Thandi"), HttpStatus.BAD_REQUEST, "WEAK_PASSWORD");
        refused(() -> PortalAccounts.forInvite(users, encoder, "new@acme.test", "long-enough", "  "), HttpStatus.BAD_REQUEST, "NAME_REQUIRED");
        assertThat(stored).isEmpty();
        PortalUser made = PortalAccounts.forInvite(users, encoder, "New@Acme.test", "long-enough", " Thandi ");
        assertThat(made.getEmail()).isEqualTo("new@acme.test");
        assertThat(made.getFullName()).isEqualTo("Thandi");
    }

    @Test
    void anInviteForSomeoneWithALoginNeedsThatPasswordAndChangesNothingElse() {
        PortalUser sam = given("sam@acme.test", "right-password");
        refused(() -> PortalAccounts.forInvite(users, encoder, "sam@acme.test", "a-new-password", "Somebody Else"), HttpStatus.CONFLICT, "ACCOUNT_EXISTS");
        PortalUser same = PortalAccounts.forInvite(users, encoder, "sam@acme.test", "right-password", "Somebody Else");
        assertThat(same == sam).isTrue();
        assertThat(same.getFullName()).isEqualTo("Sam Dube");
        assertThat(same.getPasswordHash()).isEqualTo("h:right-password");
        assertThat(stored).hasSize(1);
    }

    @Test
    void aNewPasswordEndsEarlierSignInsButNotTheOneMadeWithIt() {
        PortalUser sam = given("sam@acme.test", "right-password");
        Instant before = Instant.now().minusSeconds(900);
        assertThat(sam.accepts(before)).isTrue();                                     // never changed, as every login was before V1541
        sam.changePasswordHash("h:other");
        assertThat(sam.accepts(before)).isFalse();
        assertThat(sam.accepts(null)).isFalse();
        assertThat(sam.accepts(sam.getPasswordChangedAt().truncatedTo(java.time.temporal.ChronoUnit.SECONDS))).isTrue();   // tokens carry whole seconds
        sam.deactivate();
        assertThat(sam.accepts(Instant.now())).isFalse();
    }
}
