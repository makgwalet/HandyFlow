package za.co.handyflow.platform.identity.mfa;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.identity.application.internal.AccountSecurity;
import za.co.handyflow.platform.identity.application.internal.AuthService;
import za.co.handyflow.platform.identity.application.internal.RefreshTokenService;
import za.co.handyflow.platform.identity.dto.request.LoginRequest;
import za.co.handyflow.platform.identity.dto.request.RegistrationRequest;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.mfa.MfaService.Kind;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.Totp;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Two-step sign-in against a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class MfaIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    static final String PASSWORD = "a long password";

    @Autowired JdbcTemplate jdbc;
    @Autowired Registration registration;
    @Autowired LegalDocuments legal;
    @Autowired AuthService auth;
    @Autowired AccountSecurity security;
    @Autowired RefreshTokenService refresh;
    @Autowired MfaService mfa;

    AuthResponse me;
    TenantId company;

    @BeforeEach void anOwner() {
        String word = "m" + UUID.randomUUID().toString().substring(0, 8);
        me = registration.register(new RegistrationRequest("Thandi Mokoena", word + "@example.com", PASSWORD, word, null, "OTHER", "1", List.of(), legal.current().stream().map(LegalDocuments.Document::id).toList(), null, null), null).session();
        company = TenantId.of(me.tenantId());
    }

    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    private void graceStarted(int daysAgo) { jdbc.update("UPDATE user_mfa SET grace_started_at = now() - ? * interval '1 day' WHERE user_id = ?", daysAgo, me.userId()); }

    private String on(List<String> codes) {
        String secret = security.beginTwoStep(company, me.userId(), PASSWORD, null).secret();
        codes.addAll(security.confirmTwoStep(company, me.userId(), Totp.code(secret, Instant.now().minusSeconds(30))));   // the step before, so that this one is still free
        return secret;
    }

    @Test @DisplayName("Fourteen days of reminders, then the app has to be set up before the next session")
    void gracePeriod() {
        assertEquals(me.userId(), auth.signIn(me.email(), PASSWORD, null).session().userId());
        MfaService.Status s = security.attention(company, me.userId()).twoStep();
        assertTrue(s.required() && !s.on());
        long days = Duration.between(Instant.now(), s.due()).toHours();
        assertTrue(days >= 14 * 24 - 1 && days <= 14 * 24, "due in " + days + " hours");
        graceStarted(13);
        assertNotNull(auth.signIn(me.email(), PASSWORD, null).session());

        graceStarted(14);
        AuthService.SignIn late = auth.signIn(me.email(), PASSWORD, null);
        assertNull(late.session());
        assertEquals(Kind.SETUP, late.needs());
        refused("MFA_SETUP_REQUIRED", () -> auth.login(new LoginRequest(me.email(), PASSWORD, null)));
        refused("MFA_START_AGAIN", () -> auth.signInWithCode(late.challenge(), "123456"));   // a set-up step is not a code step
        MfaService.Setup setup = auth.beginSetup(late.challenge());
        assertTrue(setup.uri().startsWith("otpauth://totp/HandyFlow:") && setup.uri().contains(setup.secret()));
        refused("MFA_CODE_WRONG", () -> auth.confirmSetup(late.challenge(), "000000".equals(Totp.code(setup.secret(), Instant.now())) ? "000001" : "000000"));
        AuthService.SetUp done = auth.confirmSetup(late.challenge(), Totp.code(setup.secret(), Instant.now()));
        assertEquals(me.userId(), done.session().userId());
        assertEquals(10, done.recoveryCodes().size());
        assertEquals(Kind.CODE, auth.signIn(me.email(), PASSWORD, null).needs());
    }

    @Test @DisplayName("A session that is only renewed ends when the grace period does")
    void renewing() {
        RefreshTokenService.IssuedToken t = refresh.issue(me.userId(), me.tenantId(), null, null, null);
        String next = refresh.refresh(t.rawToken(), null, null, null).newRawRefreshToken();
        graceStarted(15);
        refused("MFA_SETUP_REQUIRED", () -> refresh.refresh(next, null, null, null));
        assertEquals(0L, refresh.countActiveSessions(me.userId()));
    }

    @Test @DisplayName("Someone whose rights do not need it is never asked")
    void notRequired() {
        jdbc.update("DELETE FROM role_permissions WHERE role_id IN (SELECT id FROM roles WHERE tenant_id = ?) AND permission_id IN (SELECT id FROM permissions WHERE needs_second_factor)", me.tenantId());
        assertNull(mfa.needed(me.tenantId(), me.userId(), Set.of("CUSTOMER_READ", "INVOICE_CREATE"), Instant.now().plus(Duration.ofDays(400))));
        assertEquals(Kind.SETUP, mfaAfter(15, "AP_PAY"));
    }

    private Kind mfaAfter(int days, String right) {
        mfa.needed(me.tenantId(), me.userId(), Set.of(right), Instant.now());
        return mfa.needed(me.tenantId(), me.userId(), Set.of(right), Instant.now().plus(Duration.ofDays(days)));
    }

    @Test @DisplayName("Every starting role that handles money, and every administrator, needs it")
    void whoNeedsIt() {
        assertTrue(mfa.required(me.permissions()));
        for (String role : List.of("FINANCE", "BOOKING BILLING", "PROPERTY-FINANCE", "INSURANCE-FINANCE", "INSURANCE-APPROVER", "SCM-FINANCE", "SCM-APPROVER", "CS-BILLING-CLERK"))
            assertTrue(mfa.required(jdbc.queryForList("SELECT p.permission_name FROM role_template_permissions p JOIN role_templates t USING (template_key) WHERE t.role_name = ?", String.class, role)), role);
        for (String role : List.of("BOOKING AGENT", "BOOKINGS RECEPTIONIST", "PROPERTY-AGENT", "SCM-BUYER", "SCM-AUDITOR", "PRODUCER"))
            assertFalse(mfa.required(jdbc.queryForList("SELECT p.permission_name FROM role_template_permissions p JOIN role_templates t USING (template_key) WHERE t.role_name = ?", String.class, role)), role);
    }

    @Test @DisplayName("A recovery code works once")
    void recoveryCodes() {
        List<String> codes = new java.util.ArrayList<>();
        on(codes);
        String first = codes.get(0);
        AuthService.SignIn s = auth.signIn(me.email(), PASSWORD, null);
        assertNotNull(auth.signInWithCode(s.challenge(), " " + first.toLowerCase().replace("-", " ")));
        AuthService.SignIn again = auth.signIn(me.email(), PASSWORD, null);
        refused("MFA_CODE_WRONG", () -> auth.signInWithCode(again.challenge(), first));
        assertNotNull(auth.signInWithCode(again.challenge(), codes.get(1)));
        assertEquals(8, security.attention(company, me.userId()).twoStep().recoveryCodesLeft());
        // Nothing in the database can be typed in.
        assertFalse(jdbc.queryForList("SELECT code_hash FROM user_mfa_recovery_codes WHERE user_id = ?", String.class, me.userId()).contains(MfaRules.plain(codes.get(2))));

        List<String> fresh = security.newRecoveryCodes(company, me.userId(), PASSWORD, codes.get(2));
        AuthService.SignIn last = auth.signIn(me.email(), PASSWORD, null);
        refused("MFA_CODE_WRONG", () -> auth.signInWithCode(last.challenge(), codes.get(3)));   // the old ones are gone
        assertNotNull(auth.signInWithCode(last.challenge(), fresh.get(3)));
    }

    @Test @DisplayName("A code of the app and a challenge work once too")
    void onlyOnce() {
        String secret = on(new java.util.ArrayList<>()), code = Totp.code(secret, Instant.now());
        AuthService.SignIn s = auth.signIn(me.email(), PASSWORD, null);
        assertNotNull(auth.signInWithCode(s.challenge(), code));
        refused("MFA_START_AGAIN", () -> auth.signInWithCode(s.challenge(), code));
        AuthService.SignIn t = auth.signIn(me.email(), PASSWORD, null);
        refused("MFA_CODE_WRONG", () -> auth.signInWithCode(t.challenge(), code));
        jdbc.update("UPDATE mfa_challenges SET expires_at = now() - interval '1 second' WHERE user_id = ?", me.userId());
        refused("MFA_START_AGAIN", () -> auth.signInWithCode(t.challenge(), code));
    }

    @Test @DisplayName("Five wrong codes pause it, over several sign-ins, and the right code does not help then")
    void pause() {
        List<String> codes = new java.util.ArrayList<>();
        on(codes);
        for (int i = 0; i < 4; i++) { AuthService.SignIn s = auth.signIn(me.email(), PASSWORD, null); refused("MFA_CODE_WRONG", () -> auth.signInWithCode(s.challenge(), "WRONG-CODES")); }
        AuthService.SignIn s = auth.signIn(me.email(), PASSWORD, null);
        refused("MFA_PAUSED", () -> auth.signInWithCode(s.challenge(), "WRONG-CODES"));
        refused("MFA_PAUSED", () -> auth.signInWithCode(s.challenge(), codes.get(0)));
        jdbc.update("UPDATE user_mfa SET locked_until = now() - interval '1 second' WHERE user_id = ?", me.userId());
        assertNotNull(auth.signInWithCode(s.challenge(), codes.get(0)));
    }

    @Test @DisplayName("The phone apps send the code with the password")
    void olderCallers() {
        List<String> codes = new java.util.ArrayList<>();
        on(codes);
        refused("MFA_REQUIRED", () -> auth.login(new LoginRequest(me.email(), PASSWORD, null)));
        assertNotNull(auth.login(new LoginRequest(me.email(), PASSWORD, null, codes.get(0))));
    }

    @Test @DisplayName("Moving to another phone needs the old one or a recovery code; a role that needs it cannot turn it off")
    void changing() {
        List<String> codes = new java.util.ArrayList<>();
        String old = on(codes);
        refused("PASSWORD_WRONG", () -> security.beginTwoStep(company, me.userId(), "guess", codes.get(0)));
        refused("MFA_CODE_WRONG", () -> security.beginTwoStep(company, me.userId(), PASSWORD, null));
        refused("MFA_REQUIRED_BY_ROLE", () -> security.turnOffTwoStep(company, me.userId(), PASSWORD, codes.get(0)));
        String next = security.beginTwoStep(company, me.userId(), PASSWORD, codes.get(0)).secret();
        mfa.check(me.userId(), Totp.code(old, Instant.now()), Instant.now());   // the old phone works until the new one is confirmed
        List<String> fresh = security.confirmTwoStep(company, me.userId(), Totp.code(next, Instant.now()));
        refused("MFA_CODE_WRONG", () -> mfa.check(me.userId(), codes.get(1), Instant.now()));
        mfa.check(me.userId(), fresh.get(0), Instant.now());
    }

    @Test @DisplayName("The secret is stored encrypted")
    void encrypted() {
        String secret = on(new java.util.ArrayList<>());
        assertNotEquals(secret, jdbc.queryForObject("SELECT secret FROM user_mfa WHERE user_id = ?", String.class, me.userId()));
    }
}
