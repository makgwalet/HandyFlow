package za.co.handyflow.platform.identity.accounts;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.identity.TwoCompanies;
import za.co.handyflow.platform.identity.application.internal.AccountSecurity;
import za.co.handyflow.platform.identity.application.internal.AuthService;
import za.co.handyflow.platform.identity.application.internal.RefreshTokenService;
import za.co.handyflow.platform.identity.application.internal.UserManagementService;
import za.co.handyflow.platform.identity.dto.request.ChangePasswordRequest;
import za.co.handyflow.platform.identity.dto.request.LoginRequest;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.mfa.MfaService;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** One person in more than one company, against a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class AccountsIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    static final String FIRST = "the first password", SECOND = "the second password";

    @Autowired JdbcTemplate jdbc;
    @Autowired Registration registration;
    @Autowired LegalDocuments legal;
    @Autowired Accounts accounts;
    @Autowired AuthService auth;
    @Autowired AccountSecurity security;
    @Autowired UserManagementService users;
    @Autowired RefreshTokenService refresh;
    @Autowired PasswordEncoder passwords;

    AuthResponse zeta, omega;
    String email;
    UUID atZeta, atOmega;

    /** The same person at both, with a password of their own at each. */
    @BeforeEach void somebody() {
        zeta = TwoCompanies.company(registration, legal);
        omega = TwoCompanies.company(registration, legal);
        email = "sipho" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        atZeta = TwoCompanies.person(jdbc, zeta.tenantId(), email, passwords.encode(FIRST), true);
        atOmega = TwoCompanies.person(jdbc, omega.tenantId(), email, passwords.encode(SECOND), true);
        accounts.confirmed(atZeta);
    }

    @AfterEach void leave() { TwoCompanies.nobody(); }

    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }
    private UUID accountOf(UUID user) { return jdbc.queryForObject("SELECT account_id FROM users WHERE id = ?", UUID.class, user); }
    private String slug(AuthResponse company) { return jdbc.queryForObject("SELECT slug FROM tenants WHERE id = ?", String.class, company.tenantId()); }
    private void link() { security.linkCompany(TenantId.of(zeta.tenantId()), atZeta, atOmega, SECOND); }
    private long live(UUID user) { return refresh.countActiveSessions(user); }

    @Test @DisplayName("An unconfirmed address has no account, and the database refuses to link it")
    void onlyConfirmed() {
        UUID stranger = TwoCompanies.person(jdbc, TwoCompanies.company(registration, legal).tenantId(), email, passwords.encode(FIRST), false);
        accounts.confirmed(stranger);
        assertNull(accountOf(stranger));
        assertThrows(RuntimeException.class, () -> jdbc.update("UPDATE users SET account_id = ? WHERE id = ?", accountOf(atZeta), stranger));
        assertTrue(accounts.companies(atZeta).stream().noneMatch(c -> c.membershipId().equals(stranger)));
        refused("NOT_FOUND", () -> security.linkCompany(TenantId.of(zeta.tenantId()), atZeta, stranger, FIRST));
    }

    @Test @DisplayName("The same address with another password is never merged by itself, only offered")
    void neverSilently() {
        accounts.confirmed(atOmega);
        assertNotNull(accountOf(atZeta));
        assertNull(accountOf(atOmega));
        assertEquals(List.of(Accounts.Link.LINKED, Accounts.Link.OFFERED), accounts.companies(atZeta).stream().map(Accounts.Company::link).toList());
        assertEquals(atZeta, auth.signIn(email, FIRST, null).session().userId());
        assertEquals(atOmega, auth.signIn(email, SECOND, null).session().userId());
        refused("NOT_FOUND", () -> auth.switchTo(atZeta, atOmega));
    }

    @Test @DisplayName("Whoever joined with the password they already had is linked at once")
    void joinedWithIt() {
        AuthResponse third = TwoCompanies.company(registration, legal);
        UUID atThird = TwoCompanies.person(jdbc, third.tenantId(), email, jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, atZeta), true);
        accounts.confirmed(atThird);
        assertEquals(accountOf(atZeta), accountOf(atThird));
    }

    @Test @DisplayName("Linking needs the other password, and then one password opens both")
    void linking() {
        refresh.issue(atOmega, omega.tenantId(), null, null, "Chrome");
        refused("PASSWORD_WRONG", () -> security.linkCompany(TenantId.of(zeta.tenantId()), atZeta, atOmega, FIRST));
        assertNull(accountOf(atOmega));
        link();
        assertEquals(accountOf(atZeta), accountOf(atOmega));
        assertEquals(0, live(atOmega));
        assertThrows(IllegalArgumentException.class, () -> auth.signIn(email, SECOND, null));
        AuthService.SignIn s = auth.signIn(email, FIRST, null);
        assertNull(s.session());
        assertEquals(2, s.companies().size());
        assertEquals(atOmega, auth.signIn(email, FIRST, slug(omega)).session().userId());
        for (UUID t : List.of(zeta.tenantId(), omega.tenantId()))
            assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM access_audit_events WHERE tenant_id = ? AND action = 'ACCOUNT_LINKED'", Integer.class, t));
    }

    @Test @DisplayName("Switching asks for no password and keeps the user IDs of both companies")
    void switching() {
        link();
        assertEquals(atOmega, auth.switchTo(atZeta, atOmega).session().userId());
        assertEquals(omega.tenantId(), auth.switchTo(atZeta, atOmega).session().tenantId());
        assertEquals(atZeta, auth.switchTo(atOmega, atZeta).session().userId());
    }

    @Test @DisplayName("Nobody switches to a company of somebody else, a closed membership or a suspended company")
    void switchingRefused() {
        refused("NOT_FOUND", () -> auth.switchTo(atZeta, omega.userId()));
        refused("NOT_FOUND", () -> auth.switchTo(atZeta, UUID.randomUUID()));
        link();
        jdbc.update("UPDATE users SET status = 'INACTIVE' WHERE id = ?", atOmega);
        refused("COMPANY_CLOSED", () -> auth.switchTo(atZeta, atOmega));
        jdbc.update("UPDATE users SET status = 'ACTIVE' WHERE id = ?", atOmega);
        jdbc.update("UPDATE tenants SET status = 'SUSPENDED' WHERE id = ?", omega.tenantId());
        refused("COMPANY_CLOSED", () -> auth.switchTo(atZeta, atOmega));
        assertEquals(atZeta, auth.signIn(email, FIRST, null).session().userId());
    }

    @Test @DisplayName("Switching does not go around two-step sign-in of the other company")
    void switchingNeedsTheCode() {
        link();
        jdbc.update("INSERT INTO user_mfa (user_id, tenant_id, secret, confirmed_at) VALUES (?, ?, 'x', now())", atOmega, omega.tenantId());
        AuthService.SignIn s = auth.switchTo(atZeta, atOmega);
        assertNull(s.session());
        assertEquals(MfaService.Kind.CODE, s.needs());
        assertNotNull(s.challenge());
    }

    @Test @DisplayName("A new password counts in every linked company and ends the sessions in all of them")
    void newPassword() {
        link();
        refresh.issue(atZeta, zeta.tenantId(), null, null, "Chrome");
        refresh.issue(atOmega, omega.tenantId(), null, null, "Chrome");
        users.changePassword(atZeta, TenantId.of(zeta.tenantId()), new ChangePasswordRequest(FIRST, "a third password"));
        assertEquals(0, live(atZeta) + live(atOmega));
        assertEquals(atOmega, auth.signIn(email, "a third password", slug(omega)).session().userId());
        assertThrows(IllegalArgumentException.class, () -> auth.signIn(email, FIRST, slug(omega)));
    }

    @Test @DisplayName("Unlinking keeps the password for now and stops switching")
    void unlinking() {
        link();
        refused("PASSWORD_WRONG", () -> security.unlinkCompany(TenantId.of(zeta.tenantId()), atZeta, atOmega, "wrong"));
        security.unlinkCompany(TenantId.of(zeta.tenantId()), atZeta, atOmega, FIRST);
        refused("NOT_FOUND", () -> auth.switchTo(atZeta, atOmega));
        assertEquals(atOmega, auth.signIn(email, FIRST, slug(omega)).session().userId());
        users.changePassword(atZeta, TenantId.of(zeta.tenantId()), new ChangePasswordRequest(FIRST, "a third password"));
        assertEquals(atOmega, auth.signIn(email, FIRST, slug(omega)).session().userId());
    }

    @Test @DisplayName("Naming each company in turn gives no extra tries at one password")
    void oneCountOfWrongPasswords() {
        link();
        for (int i = 0; i < 5; i++) { String wrong = "wrong " + i; assertThrows(RuntimeException.class, () -> auth.signIn(email, wrong, slug(zeta))); }
        refused("LOGIN_LOCKED", () -> auth.signIn(email, FIRST, slug(omega)));
    }

    @Test @DisplayName("The older sign-in with a company code still works")
    void slugSignIn() {
        assertEquals(atZeta, auth.login(new LoginRequest(email, FIRST, slug(zeta), null)).userId());
        assertThrows(IllegalArgumentException.class, () -> auth.login(new LoginRequest(email, SECOND, slug(zeta), null)));
    }

    @Test @DisplayName("Two confirmations at the same moment give one account")
    void atOnce() throws Exception {
        String other = "both" + UUID.randomUUID().toString().substring(0, 8) + "@example.com", hash = passwords.encode(FIRST);
        UUID a = TwoCompanies.person(jdbc, zeta.tenantId(), other, hash, true), b = TwoCompanies.person(jdbc, omega.tenantId(), other, hash, true);
        Thread one = new Thread(() -> accounts.confirmed(a)), two = new Thread(() -> accounts.confirmed(b));
        one.start(); two.start(); one.join(); two.join();
        assertEquals(accountOf(a), accountOf(b));
        assertNotNull(accountOf(a));
    }
}
