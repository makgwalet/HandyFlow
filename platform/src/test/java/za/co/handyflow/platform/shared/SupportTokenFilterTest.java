package za.co.handyflow.platform.shared;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.shared.SupportGate.Answer;
import za.co.handyflow.platform.shared.SupportGate.Hidden;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/** The filter with a real token of a support session: without an open session the request never reaches a controller. */
class SupportTokenFilterTest {

    private static final String SECRET = "test-secret-key-must-be-at-least-256-bits-long-for-hs256!!";
    private static final UUID SESSION = UUID.randomUUID(), TENANT = UUID.randomUUID();
    private final JwtAuthFilter filter = new JwtAuthFilter(new JwtService(SECRET, 900_000L));
    private final AtomicBoolean reached = new AtomicBoolean();

    private void gate(SupportGate gate) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        if (gate != null) beans.addBean("gate", gate);
        ReflectionTestUtils.setField(filter, "supportGate", beans.getBeanProvider(SupportGate.class));
    }

    private static String token(UUID session) {
        var b = Jwts.builder().subject("IMPERSONATION").claim("tenantId", TENANT.toString()).claim("role", "IMPERSONATION").claim("permissions", List.of("CUSTOMER_READ")).expiration(new Date(System.currentTimeMillis() + 60_000));
        if (session != null) b.claim("sessionId", session.toString());
        return b.signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private MockHttpServletResponse call(String token, String type, String body) throws Exception {
        reached.set(false);
        MockHttpServletRequest q = new MockHttpServletRequest("GET", "/api/v1/crm/customers");
        q.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse a = new MockHttpServletResponse();
        filter.doFilter(q, a, (x, y) -> {
            reached.set(true);
            assertThat(TenantContext.isImpersonation()).isTrue();
            y.setContentType(type);
            y.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        });
        return a;
    }

    @Test @DisplayName("No session means no customer data: closed, unknown, or nobody there to ask")
    void closed() throws Exception {
        gate((s, t, m, p) -> Answer.closed("SUPPORT_SESSION_ENDED", "over"));
        assertThat(call(token(SESSION), "application/json", "{}").getStatus()).isEqualTo(401);
        assertThat(reached).isFalse();
        gate((s, t, m, p) -> Answer.closed("SUPPORT_MODULE_CLOSED", "no"));
        assertThat(call(token(SESSION), "application/json", "{}").getStatus()).isEqualTo(403);
        assertThat(reached).isFalse();
        gate(null);
        assertThat(call(token(SESSION), "application/json", "{}").getStatus()).isEqualTo(401);
        assertThat(reached).isFalse();
        gate((s, t, m, p) -> new Answer(null, null, Set.of()));
        assertThat(call(token(null), "application/json", "{}").getStatus()).as("a token of before this change names no session").isEqualTo(401);
        assertThat(reached).isFalse();
    }

    @Test @DisplayName("An open session gets the answer with the sensitive values taken out, and the length fits")
    void masked() throws Exception {
        gate((s, t, m, p) -> { assertThat(s).isEqualTo(SESSION); assertThat(t).isEqualTo(TENANT); return new Answer(null, null, EnumSet.allOf(Hidden.class)); });
        MockHttpServletResponse a = call(token(SESSION), "application/json", "{\"data\":[{\"name\":\"Fresh Fish\",\"idNumber\":\"8001015009087\",\"grossSalary\":25000}]}");
        assertThat(a.getStatus()).isEqualTo(200);
        assertThat(a.getContentAsString()).contains("Fresh Fish").doesNotContain("8001015009087").doesNotContain("25000");
        assertThat(a.getContentLength()).isEqualTo(a.getContentAsByteArray().length);
    }

    @Test @DisplayName("A file does not leave, because nothing in it can be hidden")
    void file() throws Exception {
        gate((s, t, m, p) -> new Answer(null, null, Set.of()));
        MockHttpServletResponse a = call(token(SESSION), "application/pdf", "%PDF pay");
        assertThat(a.getStatus()).isEqualTo(403);
        assertThat(a.getContentAsString()).contains("SUPPORT_FILE_HIDDEN").doesNotContain("%PDF");
    }
}
