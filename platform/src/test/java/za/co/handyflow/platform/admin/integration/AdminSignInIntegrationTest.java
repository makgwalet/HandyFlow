package za.co.handyflow.platform.admin.integration;

import org.junit.jupiter.api.BeforeEach;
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
import za.co.handyflow.platform.admin.application.internal.AdminAuthService;
import za.co.handyflow.platform.admin.dto.AdminLoginRequest;
import za.co.handyflow.platform.admin.dto.AdminTotpRequest;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Admin sign-in against a real database: the count of wrong answers survives the error that follows it, the sixth is locked, the seeded
 * account is dead, and the first owner comes from the environment.
 * Needs Docker; skipped, not failed, without it.
 *
 * NOT RUN where it was written (no Docker or Maven there): run it with `mvn -Dtest=AdminSignInIntegrationTest test`.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class AdminSignInIntegrationTest {

    static final String FIRST = "first.owner@handyflow.co.za", PASSWORD = "seven yellow bakkies", EMAIL = "locktest@handyflow.co.za";

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        r.add("handyflow.admin.bootstrap.email", () -> FIRST);
        r.add("handyflow.admin.bootstrap.password", () -> PASSWORD);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired AdminAuthService auth;
    @Autowired PasswordEncoder encoder;

    UUID id;

    @BeforeEach void anAdminWithTwoFactor() {
        id = UUID.randomUUID();
        jdbc.update("DELETE FROM admin_users WHERE email = ?", EMAIL);
        jdbc.update("INSERT INTO admin_users (id, email, password_hash, full_name, role, totp_enabled, totp_secret) VALUES (?, ?, ?, 'Lock Test', 'SUPERADMIN', true, 'JBSWY3DPEHPK3PXP')",
                id, EMAIL, encoder.encode(PASSWORD));
    }

    private String password(String email, String password) {
        return catchThrowableOfType(() -> auth.login(new AdminLoginRequest(email, password), "127.0.0.1"), HandyFlowException.class).getErrorCode();
    }

    private String wrongCode(String partial) {   // letters can never match
        return catchThrowableOfType(() -> auth.verifyTotp(new AdminTotpRequest(partial, "abcdef"), "127.0.0.1"), HandyFlowException.class).getErrorCode();
    }

    private int count() { return jdbc.queryForObject("SELECT failed_attempts FROM admin_users WHERE id = ?", Integer.class, id); }

    @Test void theSixthWrongCodeIsLockedAndTheCountSurvivesTheError() {
        String partial = auth.login(new AdminLoginRequest(EMAIL, PASSWORD), "127.0.0.1").token();
        for (int i = 1; i <= 5; i++) {
            assertThat(wrongCode(partial)).isEqualTo("INVALID_TOTP");
            assertThat(count()).isEqualTo(i);
        }
        assertThat(wrongCode(partial)).isEqualTo("ACCOUNT_LOCKED");
        assertThat(password(EMAIL, PASSWORD)).as("the right password waits too").isEqualTo("ACCOUNT_LOCKED");
        assertThat(count()).as("nothing is counted while locked").isEqualTo(5);
    }

    @Test void wrongPasswordsAreKeptAndARightPasswordAloneDoesNotClearThem() {
        for (int i = 0; i < 4; i++) password(EMAIL, "wrong");
        String partial = auth.login(new AdminLoginRequest(EMAIL, PASSWORD), "127.0.0.1").token();
        assertThat(count()).isEqualTo(4);
        assertThat(wrongCode(partial)).isEqualTo("INVALID_TOTP");
        assertThat(wrongCode(partial)).isEqualTo("ACCOUNT_LOCKED");
    }

    @Test void theLockEndsAfterFifteenMinutesAndTheCountStartsAgain() {
        for (int i = 0; i < 5; i++) password(EMAIL, "wrong");
        assertThat(jdbc.queryForObject("SELECT locked_until BETWEEN LOCALTIMESTAMP + interval '14 minutes' AND LOCALTIMESTAMP + interval '15 minutes' FROM admin_users WHERE id = ?", Boolean.class, id)).isTrue();
        jdbc.update("UPDATE admin_users SET locked_until = LOCALTIMESTAMP - interval '1 second' WHERE id = ?", id);
        assertThat(password(EMAIL, "wrong")).isEqualTo("INVALID_CREDENTIALS");
        assertThat(count()).isEqualTo(1);
    }

    @Test void theSeededAdminIsDisabledAndCannotSignInEvenWithAPasswordThatFits() {
        String seeded = "superadmin@handyflow.co.za";
        assertThat(jdbc.queryForObject("SELECT active FROM admin_users WHERE email = ?", Boolean.class, seeded)).isFalse();
        jdbc.update("UPDATE admin_users SET password_hash = ? WHERE email = ?", encoder.encode(PASSWORD), seeded);
        assertThat(password(seeded, PASSWORD)).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test void theFirstOwnerWasCreatedAndStillHasTwoFactorAndANewPasswordAhead() {
        assertThat(jdbc.queryForObject("SELECT must_change_password AND active AND NOT totp_enabled FROM admin_users WHERE email = ?", Boolean.class, FIRST)).isTrue();
        assertThat(auth.login(new AdminLoginRequest(FIRST, PASSWORD), "127.0.0.1").state()).isEqualTo("TOTP_SETUP_REQUIRED");
    }
}
