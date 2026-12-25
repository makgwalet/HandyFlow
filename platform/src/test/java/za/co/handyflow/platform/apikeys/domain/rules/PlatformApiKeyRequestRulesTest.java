package za.co.handyflow.platform.apikeys.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRequestRules.KeyRow;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRequestRules.Outcome;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRequestRules.Standing;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** What lets a request in on a platform API key (patch 1007, owner decision 0800), and how the filter, config and migration are wired. */
class PlatformApiKeyRequestRulesTest {
    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final String SECRET = "A".repeat(43);
    private static final String KEY = PlatformApiKeyRules.format(true, "ab12cd34", SECRET);
    private static final List<String> ROUTES = List.of("GET /api/v1/orders/**", "POST /api/v1/orders", "GET /api/v1/stock/*/levels");

    private static KeyRow row(String status, String env, Instant exp) {
        return new KeyRow(UUID.randomUUID(), UUID.randomUUID(), "shop", env, PlatformApiKeyRules.hash(KEY), status, exp, List.of("ORDER_READ"));
    }
    private static Outcome check(String key, KeyRow r, String env, String m, String path, List<String> routes, Standing s) {
        return PlatformApiKeyRequestRules.check(key, r, env, m, path, routes, s, NOW);
    }
    private static Outcome ok(String m, String path) { return check(KEY, row("ACTIVE", "LIVE", null), "LIVE", m, path, ROUTES, Standing.FULL); }

    @Test void onlyABearerWithTheKeyPrefixIsAKeyAttempt() {
        assertThat(PlatformApiKeyRequestRules.presented("Bearer " + KEY)).isEqualTo(KEY);
        assertThat(PlatformApiKeyRequestRules.presented("Bearer " + KEY + "  ")).isEqualTo(KEY);
        for (String h : new String[]{null, "", "Bearer eyJhbGciOi", "ApiKey " + KEY, "bearer " + KEY, KEY, "Bearer hfk"})
            assertThat(PlatformApiKeyRequestRules.presented(h) == null).as(String.valueOf(h)).isTrue();
    }

    @Test void aGoodKeyOnARegisteredRouteIsLetIn() {
        assertThat(ok("GET", "/api/v1/orders")).isEqualTo(Outcome.OK);
        assertThat(ok("GET", "/api/v1/orders/123/lines")).isEqualTo(Outcome.OK);
        assertThat(ok("POST", "/api/v1/orders")).isEqualTo(Outcome.OK);
        assertThat(ok("GET", "/api/v1/stock/9/levels")).isEqualTo(Outcome.OK);
    }

    @Test void aMalformedUnknownOrWrongKeyIsRefusedWithTheSamePlainAnswer() {
        assertThat(check("hfk_nonsense", null, "LIVE", "GET", "/api/v1/orders", ROUTES, Standing.FULL)).isEqualTo(Outcome.MALFORMED);
        assertThat(check(KEY, null, "LIVE", "GET", "/api/v1/orders", ROUTES, Standing.FULL)).isEqualTo(Outcome.UNKNOWN_KEY);
        String other = PlatformApiKeyRules.format(true, "ab12cd34", "B".repeat(43));
        assertThat(check(other, row("ACTIVE", "LIVE", null), "LIVE", "GET", "/api/v1/orders", ROUTES, Standing.FULL)).isEqualTo(Outcome.WRONG_SECRET);
        for (Outcome o : new Outcome[]{Outcome.MALFORMED, Outcome.UNKNOWN_KEY, Outcome.WRONG_SECRET, Outcome.NOT_ACTIVE, Outcome.WRONG_ENVIRONMENT}) {
            assertThat(o.status()).isEqualTo(401);
            assertThat(o.message()).isEqualTo("Invalid or expired API key.");
        }
    }

    @Test void aKeyThatIsPendingRevokedOrExpiredIsRefused() {
        for (String st : new String[]{"PENDING_APPROVAL", "REVOKED"})
            assertThat(check(KEY, row(st, "LIVE", null), "LIVE", "GET", "/api/v1/orders", ROUTES, Standing.FULL)).as(st).isEqualTo(Outcome.NOT_ACTIVE);
        assertThat(check(KEY, row("ACTIVE", "LIVE", NOW.minusSeconds(1)), "LIVE", "GET", "/api/v1/orders", ROUTES, Standing.FULL)).isEqualTo(Outcome.NOT_ACTIVE);
        assertThat(check(KEY, row("ACTIVE", "LIVE", NOW.plusSeconds(60)), "LIVE", "GET", "/api/v1/orders", ROUTES, Standing.FULL)).isEqualTo(Outcome.OK);
    }

    @Test void aKeyWorksOnlyOnAServerOfItsOwnEnvironment() {
        assertThat(check(KEY, row("ACTIVE", "LIVE", null), "TEST", "GET", "/api/v1/orders", ROUTES, Standing.FULL)).isEqualTo(Outcome.WRONG_ENVIRONMENT);
        String testKey = PlatformApiKeyRules.format(false, "ab12cd34", SECRET);
        KeyRow liveRowWithTestKey = new KeyRow(UUID.randomUUID(), UUID.randomUUID(), "shop", "LIVE", PlatformApiKeyRules.hash(testKey), "ACTIVE", null, List.of("X_Y"));
        assertThat(check(testKey, liveRowWithTestKey, "LIVE", "GET", "/api/v1/orders", ROUTES, Standing.FULL)).isEqualTo(Outcome.WRONG_ENVIRONMENT);
    }

    @Test void theHardLimitsRefuseEvenARegisteredRoute() {
        List<String> everything = List.of("GET /api/v1/orders/**");
        for (String p : new String[]{"/api/v1/auth/login", "/api/v1/admin/tenants", "/api/v1/identity/users", "/api/v1/users", "/api/v1/roles/1", "/api/v1/platform/api-keys",
                "/api/v1/settings/mail", "/api/v1/payroll/runs", "/api/v1/hr/payroll/runs", "/api/v1/accounting/ledger/entries", "/api/v1/accounting/journals", "/api/v1/accounting/posting-problems",
                "/api/v1/banking/bank-accounts", "/api/v1/billing/payments", "/api/v1/pos/payments", "/api/v1/security/sessions", "/api/v1/auth/refresh-token", "/api/v1/guard/sessions",
                "/api/v1/portal/me", "/api/v1/orders/../auth/login", "/api/v1/orders/%2e%2e/auth", "/api/v1/orders//x", "/api/v1/orders;x=1/y", "/actuator/health", "/api/v1/ORDERS/../Auth"})
            assertThat(PlatformApiKeyRequestRules.hardLimit(p) != null).as(p).isTrue();
        assertThat(check(KEY, row("ACTIVE", "LIVE", null), "LIVE", "GET", "/api/v1/payroll/runs", List.of("GET /api/v1/**"), Standing.FULL)).isEqualTo(Outcome.HARD_LIMIT);
        assertThat(check(KEY, row("ACTIVE", "LIVE", null), "LIVE", "GET", "/api/v1/users", everything, Standing.FULL)).isEqualTo(Outcome.HARD_LIMIT);
        assertThat(PlatformApiKeyRequestRules.hardLimit("/api/v1/orders/123") == null).isTrue();
        assertThat(Outcome.HARD_LIMIT.status()).isEqualTo(403);
    }

    @Test void aRouteEntryThatReachesAForbiddenAreaOrIsTooWideIsRefusedAtRegistration() {
        for (String bad : new String[]{null, "", "GET", "GET api/v1/x", "FETCH /api/v1/x", "GET /api/v1/**", "GET /api/v1/*", "GET /api/v1/auth/**", "GET /api/v1/*/users", "POST /api/v1/payments",
                "GET /api/v1/**/x", "GET /api/v1/or*ders", "GET /api/v1//x", "GET /api/v1/x y", "GET /other/x", "GET /api/v1/payroll/**", "DELETE /api/v1/platform/api-keys/*"})
            assertThat(PlatformApiKeyRequestRules.routeProblem(bad) != null).as(String.valueOf(bad)).isTrue();
        for (String good : ROUTES) assertThat(PlatformApiKeyRequestRules.routeProblem(good) == null).as(good).isTrue();
        assertThat(PlatformApiKeyRequestRules.usableRoutes(List.of("GET /api/v1/orders/**", "GET /api/v1/**", "junk")).size()).isEqualTo(1);
    }

    @Test void aMethodOrPathNobodyRegisteredIsNotReachable() {
        assertThat(ok("DELETE", "/api/v1/orders/1")).isEqualTo(Outcome.NOT_REGISTERED);
        assertThat(ok("POST", "/api/v1/orders/1")).isEqualTo(Outcome.NOT_REGISTERED);
        assertThat(ok("GET", "/api/v1/stock")).isEqualTo(Outcome.NOT_REGISTERED);
        assertThat(ok("GET", "/api/v1/stock/9/levels/extra")).isEqualTo(Outcome.NOT_REGISTERED);
        assertThat(ok("GET", "/api/v1/invoices")).isEqualTo(Outcome.NOT_REGISTERED);
        assertThat(ok("GET", "/api/v1/orderss")).isEqualTo(Outcome.NOT_REGISTERED);
        assertThat(check(KEY, row("ACTIVE", "LIVE", null), "LIVE", "GET", "/api/v1/orders", List.of(), Standing.FULL)).isEqualTo(Outcome.NOT_REGISTERED);
        assertThat(check(KEY, row("ACTIVE", "LIVE", null), "LIVE", "GET", "/api/v1/orders", null, Standing.FULL)).isEqualTo(Outcome.NOT_REGISTERED);
        assertThat(PlatformApiKeyRequestRules.registered("get", "/api/v1/orders", ROUTES)).isTrue();
        assertThat(PlatformApiKeyRequestRules.registered("GET", "/api/v1/orders", List.of("GET /api/v1/**"))).isFalse();
    }

    @Test void aSuspendedCompanyIsReadOnlyAndACancelledOneIsRefused() {
        assertThat(check(KEY, row("ACTIVE", "LIVE", null), "LIVE", "GET", "/api/v1/orders", ROUTES, Standing.READ_ONLY)).isEqualTo(Outcome.OK);
        assertThat(check(KEY, row("ACTIVE", "LIVE", null), "LIVE", "POST", "/api/v1/orders", ROUTES, Standing.READ_ONLY)).isEqualTo(Outcome.COMPANY_READ_ONLY);
        assertThat(check(KEY, row("ACTIVE", "LIVE", null), "LIVE", "GET", "/api/v1/orders", ROUTES, Standing.BLOCKED)).isEqualTo(Outcome.COMPANY_BLOCKED);
        assertThat(Outcome.COMPANY_BLOCKED.status()).isEqualTo(403);
    }

    @Test void aKeyNeverCarriesAKeyManagementRight() {
        assertThat(PlatformApiKeyRequestRules.authorities(List.of("ORDER_READ", "PLATFORM_API_KEYS_MANAGE", "PLATFORM_API_KEYS_APPROVE", "STOCK_READ")).toString()).isEqualTo("[ORDER_READ, STOCK_READ]");
        assertThat(PlatformApiKeyRequestRules.authorities(null).isEmpty()).isTrue();
    }

    @Test void theLoggedPathHasNoNewlinesAndIsShort() {
        assertThat(PlatformApiKeyRequestRules.loggedPath("/api/v1/a\r\nb")).isEqualTo("/api/v1/a??b");
        assertThat(PlatformApiKeyRequestRules.loggedPath("x".repeat(500)).length()).isEqualTo(300);
        assertThat(PlatformApiKeyRequestRules.loggedPath(null)).isEqualTo("");
        assertThat(PlatformApiKeyRequestRules.isWrite("post") && PlatformApiKeyRequestRules.isWrite("DELETE") && !PlatformApiKeyRequestRules.isWrite("GET")).isTrue();
    }

    // ---- wiring (source text; Spring cannot run here) ----
    private static String src(String p) throws IOException {
        Path root = Path.of("src/main/java/za/co/handyflow/platform");
        return Files.readString(root.resolve(p)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    @Test void theFilterIsOffByDefaultAndSetsNoUser() throws IOException {
        String f = src("apikeys/infrastructure/PlatformApiKeyAuthFilter.java");
        assertThat(f.contains("!properties.isEnabled()")).isTrue();
        assertThat(f.contains("TenantContext.setUserId")).isFalse();
        assertThat(f.contains("TenantContext.clear()") && f.contains("SecurityContextHolder.clearContext()")).isTrue();
        assertThat(f.contains("PlatformApiKeyRequestRules.check(")).isTrue();
        String p = src("apikeys/config/PlatformApiKeyProperties.java");
        assertThat(p.contains("boolean enabled = false") && p.contains("\"LIVE\"") && p.contains("new HashMap<>()")).isTrue();
        String cfg = src("config/SecurityConfig.java");
        assertThat(cfg.contains("addFilterBefore(platformApiKeyAuthFilter, UsernamePasswordAuthenticationFilter.class)")).isTrue();
        assertThat(cfg.contains("addFilterBefore(apiKeyAuthFilter, UsernamePasswordAuthenticationFilter.class)")).isTrue();
    }

    @Test void theFilterNeverLogsTheKeyOrTheMessageOfAnError() throws IOException {
        String f = src("apikeys/infrastructure/PlatformApiKeyAuthFilter.java");
        for (String line : f.split("\n")) if (line.contains("log.")) assertThat(line.contains("presented") || line.contains("getMessage") || line.contains("getHeader")).as(line).isFalse();
        String s = src("apikeys/application/internal/PlatformApiKeyAuthService.java");
        assertThat(s.contains("log.")).isFalse();
        assertThat(s.contains("secret_hash") && !s.contains("INSERT INTO platform_api_key_access (tenant_id, key_id, method, path, outcome, remote_ip) VALUES (?, ?, ?, ?, ?, ?)") == false).isTrue();
    }

    @Test void everyAccessQueryIsForOneCompanyAndTheEndpointNeedsTheManageRight() throws IOException {
        String s = src("apikeys/application/internal/PlatformApiKeyAuthService.java");
        assertThat(s.contains("FROM platform_api_key_access WHERE tenant_id = ? AND key_id = ?")).isTrue();
        String c = src("apikeys/api/PlatformApiKeyController.java");
        int i = c.indexOf("@GetMapping(\"/{id}/access\")");
        assertThat(i > 0 && c.substring(i, i + 80).contains("@PreAuthorize(MANAGE)")).isTrue();
        assertThat(c.contains("service.get(TenantContext.getTenantIdAsObject(), id);")).isTrue();
        String cfg = src("config/package-info.java");
        assertThat(cfg.contains("\"apikeys::*\"")).isTrue();
    }

    @Test void theMigrationIsAppendOnlyAndSafeToRunTwice() throws IOException {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1502__platform_api_key_access.sql")).replaceAll("(?m)--.*$", "");
        assertThat(m.contains("CREATE TABLE IF NOT EXISTS platform_api_key_access")).isTrue();
        assertThat(m.contains("BEFORE UPDATE OR DELETE ON platform_api_key_access")).isTrue();
        assertThat(m.contains("DROP TRIGGER IF EXISTS trg_platform_api_key_access_locked")).isTrue();
        assertThat(m.contains("CREATE INDEX IF NOT EXISTS")).isTrue();
        assertThat(m.toLowerCase().contains("secret_hash") || m.toLowerCase().contains("authorization") || m.toLowerCase().contains("query")).isFalse();
    }

    @Test void theGrantableListIsOnlyWhatTheCallerHoldsAndNeverAKeyManagementRight() throws IOException {
        String svc = src("apikeys/application/internal/PlatformApiKeyService.java");
        assertThat(svc.contains("PlatformApiKeyRules.permissionsProblem(List.of(n)) == null")).isTrue();
        assertThat(svc.contains("SELECT name, description, sensitivity FROM permissions WHERE name = ANY (?) ORDER BY name")).isTrue();
        assertThat(svc.contains("if (names.isEmpty()) return List.of();")).isTrue();
        assertThat(svc.contains("PlatformApiKeyRules.isHighRisk(rs.getString(1), rs.getString(3))")).isTrue();
        String c = src("apikeys/api/PlatformApiKeyController.java");
        int i = c.indexOf("@GetMapping(\"/permissions\")");
        assertThat(i > 0 && c.substring(i, i + 60).contains("@PreAuthorize(MANAGE)")).isTrue();
        assertThat(c.contains("service.grantable(held(auth))")).isTrue();
    }
}
