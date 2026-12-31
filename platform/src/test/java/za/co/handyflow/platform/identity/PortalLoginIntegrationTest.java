package za.co.handyflow.platform.identity;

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
import za.co.handyflow.platform.identity.application.internal.PortalAccountService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalAccounts;
import za.co.handyflow.platform.shared.PortalDoor;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalPasswordResetService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** A portal login and its password against a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class PortalLoginIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    @Autowired PortalUserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired PortalJwtService jwt;
    @Autowired PortalPasswordResetService resets;
    @Autowired PortalAccountService service;
    @Autowired JdbcTemplate jdbc;

    private PortalUser someone() {
        return users.save(PortalUser.create("p" + UUID.randomUUID() + "@example.com", encoder.encode("first password"), "Thandi"));
    }

    @Test @DisplayName("A reset ends the sign-ins from before it, works once, and leaves the new password")
    void reset() throws Exception {
        PortalUser me = someone();
        String before = jwt.generateToken(me.getId(), me.getEmail());
        assertTrue(jwt.isTokenValid(before));
        Thread.sleep(1100);   // tokens carry whole seconds
        String link = resets.issue(me.getId());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM portal_password_resets WHERE token_hash = ?", Integer.class, link), "only a hash is stored");
        service.resetPassword(PortalDoor.LEGAL, link, "second password");
        assertFalse(jwt.isTokenValid(before));
        assertThrows(HandyFlowException.class, () -> service.resetPassword(PortalDoor.LEGAL, link, "third password"));
        assertThrows(HandyFlowException.class, () -> PortalAccounts.signIn(users, encoder, me.getEmail(), "first password"));
        PortalUser again = PortalAccounts.signIn(users, encoder, me.getEmail(), "second password");
        assertTrue(jwt.isTokenValid(jwt.generateToken(again.getId(), again.getEmail())));
    }

    @Test @DisplayName("Changing the password keeps this sign-in through its new token and ends the others")
    void change() throws Exception {
        PortalUser me = someone();
        String other = jwt.generateToken(me.getId(), me.getEmail());
        Thread.sleep(1100);
        String mine = service.changePassword(me.getId(), PortalDoor.FUEL, "first password", "second password");
        assertTrue(jwt.isTokenValid(mine));
        assertFalse(jwt.isTokenValid(other));
    }

    @Test @DisplayName("A login that is switched off, or is gone, cannot use its token")
    void switchedOff() {
        PortalUser me = someone();
        String token = jwt.generateToken(me.getId(), me.getEmail());
        jdbc.update("UPDATE portal_users SET active = false WHERE id = ?", me.getId());
        assertFalse(jwt.isTokenValid(token));
        assertFalse(jwt.isTokenValid(jwt.generateToken(UUID.randomUUID(), "x@example.com")));
    }
}
