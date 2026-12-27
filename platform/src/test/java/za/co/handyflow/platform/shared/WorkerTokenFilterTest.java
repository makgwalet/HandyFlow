package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** The filter with real tokens: who gets through to the rest of the application, and as what. */
class WorkerTokenFilterTest {

    private final JwtService jwt = new JwtService("test-secret-key-must-be-at-least-256-bits-long-for-hs256!!", 900_000L);
    private final JwtAuthFilter filter = new JwtAuthFilter(jwt);
    private final UUID person = UUID.randomUUID(), tenant = UUID.randomUUID();
    private boolean gateOpen = true;

    private static final WorkerApp APP = new WorkerApp() {
        public String key() { return "test-app"; }
        public String name() { return "Test"; }
        public String moduleKey() { return "fuel"; }
        public Set<String> permissions() { return Set.of("FUEL_DRIVER"); }
        public List<Route> routes() { return List.of(new Route("GET", "/api/v1/fuel/driver/loads")); }
    };

    @BeforeEach void wire() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("gate", (WorkerGate) t -> gateOpen);
        ReflectionTestUtils.setField(filter, "workerApps", new WorkerApps(List.of(APP)));
        ReflectionTestUtils.setField(filter, "workerGate", beans.getBeanProvider(WorkerGate.class));
    }

    private String app(boolean sendOnly) { return jwt.generateWorkerToken(person, tenant, "S", "D", Set.of("FUEL_DRIVER"), 0, Long.MAX_VALUE, new WorkerToken("test-app", UUID.randomUUID(), UUID.randomUUID(), sendOnly)); }
    private String web() { return jwt.generateToken(person, tenant, "a@example.com", "A", "B", Set.of("INVOICE_READ")); }

    /** The rights with which the request went on, or the answer of the filter. */
    private String call(String method, String path, String token) throws Exception {
        MockHttpServletRequest q = new MockHttpServletRequest(method, path);
        q.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse a = new MockHttpServletResponse();
        AtomicReference<String> as = new AtomicReference<>();
        filter.doFilter(q, a, (x, y) -> {
            var who = SecurityContextHolder.getContext().getAuthentication();
            as.set(who == null ? "nobody" : who.getAuthorities().stream().map(GrantedAuthority::getAuthority).sorted().collect(Collectors.joining(",")));
        });
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        return as.get() != null ? as.get() : a.getStatus() + " " + a.getContentAsString().replaceAll(".*\"errorCode\":\"([A-Z_]+)\".*", "$1");
    }

    @Test @DisplayName("A worker reaches the app and nothing else, not even a public page")
    void worker() throws Exception {
        assertThat(call("GET", "/api/v1/fuel/driver/loads", app(false))).isEqualTo("FUEL_DRIVER,WORKER_APP");
        assertThat(call("POST", "/api/v1/sync/test-app/batches", app(false))).isEqualTo("FUEL_DRIVER,WORKER_APP");
        for (String path : new String[]{"/api/v1/identity/users", "/api/v1/fuel/deliveries", "/api/v1/billing/modules", "/api/v1/sync/other/batches", "/api/v1/people/" + person + "/access"})
            assertThat(call("GET", path, app(false))).as(path).isEqualTo("403 WRONG_AUDIENCE");
        assertThat(call("POST", "/api/v1/fuel/driver/loads", app(false))).isEqualTo("403 WRONG_AUDIENCE");
    }

    @Test @DisplayName("A token that may only send has no right of the app")
    void sendOnly() throws Exception {
        assertThat(call("POST", "/api/v1/sync/test-app/batches", app(true))).isEqualTo("WORKER_SEND");
        assertThat(call("GET", "/api/v1/fuel/driver/loads", app(true))).isEqualTo("403 WRONG_AUDIENCE");
    }

    @Test @DisplayName("A token of the web does not reach what only an app needs; the rest is as before")
    void web_() throws Exception {
        assertThat(call("GET", "/api/v1/invoicing/invoices", web())).isEqualTo("INVOICE_READ");
        assertThat(call("GET", "/api/v1/fuel/driver/loads", web())).isEqualTo("INVOICE_READ");   // the app with an email sign-in, for this release
        assertThat(call("POST", "/api/v1/sync/test-app/batches", web())).isEqualTo("403 WRONG_AUDIENCE");
        assertThat(call("POST", "/api/v1/worker/pin", web())).isEqualTo("403 WRONG_AUDIENCE");
    }

    @Test @DisplayName("A phone that was blocked is out, and an old token does not get in the way of signing in again")
    void blocked() throws Exception {
        gateOpen = false;
        assertThat(call("GET", "/api/v1/fuel/driver/loads", app(false))).isEqualTo("401 SESSION_ENDED");
        assertThat(call("POST", "/api/v1/auth/worker-sessions", app(false))).isEqualTo("nobody");
        ReflectionTestUtils.setField(filter, "workerGate", null);
        gateOpen = true;
        assertThat(call("GET", "/api/v1/fuel/driver/loads", app(false))).isEqualTo("401 SESSION_ENDED");   // not wired: closed, not open
    }
}
