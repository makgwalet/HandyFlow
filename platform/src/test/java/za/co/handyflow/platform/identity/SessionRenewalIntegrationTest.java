package za.co.handyflow.platform.identity;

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
import za.co.handyflow.platform.identity.application.internal.RefreshTokenService;
import za.co.handyflow.platform.identity.dto.request.RegistrationRequest;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The browser session across page loads, against a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class SessionRenewalIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    static final String PASSWORD = "a long password";

    @Autowired JdbcTemplate jdbc;
    @Autowired Registration registration;
    @Autowired LegalDocuments legal;
    @Autowired RefreshTokenService refresh;

    AuthResponse me;

    @BeforeEach void anOwner() {
        String word = "m" + UUID.randomUUID().toString().substring(0, 8);
        me = registration.register(new RegistrationRequest("Thandi Mokoena", word + "@example.com", PASSWORD, word, null, "OTHER", "1", List.of(), legal.current().stream().map(LegalDocuments.Document::id).toList(), null, null), null).session();
    }

    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    private String signedIn() { return refresh.issue(me.userId(), me.tenantId(), null, null, "Chrome").rawToken(); }
    private String renew(String token) { return renew(token, "Chrome"); }
    private String renew(String token, String browser) { return refresh.refresh(token, null, null, browser).newRawRefreshToken(); }
    private long live() { return refresh.countActiveSessions(me.userId()); }

    @Test @DisplayName("A reload that lost the answer gets a new one, and only that one works")
    void lostAnswer() {
        String first = signedIn();
        String lost = renew(first), again = renew(first), third = renew(first);
        assertEquals(1, live());
        refused("SESSION_ENDED", () -> renew(lost));
        refused("SESSION_ENDED", () -> renew(again));
        assertNotNull(renew(third));
        assertEquals(1, live());
    }

    @Test @DisplayName("The old token is theft once its replacement was used")
    void replacementUsed() {
        String first = signedIn();
        renew(renew(first));
        refused("REFRESH_TOKEN_REUSE_DETECTED", () -> renew(first));
        assertEquals(0, live());
    }

    @Test @DisplayName("The old token is theft from another browser")
    void anotherBrowser() {
        String first = signedIn();
        renew(first);
        refused("REFRESH_TOKEN_REUSE_DETECTED", () -> renew(first, "curl"));
        assertEquals(0, live());
    }

    @Test @DisplayName("The old token is theft after half a minute, however often it was repeated in between")
    void tooLate() {
        String first = signedIn();
        renew(first);
        renew(first);
        jdbc.update("UPDATE refresh_tokens SET revoked_at = revoked_at - interval '31 seconds' WHERE user_id = ? AND replaced_by_token_hash IS NOT NULL", me.userId());
        refused("REFRESH_TOKEN_REUSE_DETECTED", () -> renew(first));
        assertEquals(0, live());
    }
}
