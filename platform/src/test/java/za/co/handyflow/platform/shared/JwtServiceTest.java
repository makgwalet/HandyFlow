package za.co.handyflow.platform.shared;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression test for the NPE found while investigating the Admin Console
 * impersonation flow (see JwtService.extractPermissions Javadoc and
 * PLATFORM-ENGINES-PROGRESS.md): a token with no "permissions" claim at
 * all — exactly the shape AdminAuthService.generateImpersonationToken()
 * issues — used to throw a NullPointerException instead of being treated
 * as "no permissions granted".
 */
class JwtServiceTest {

    private static final String SECRET =
            "test-secret-key-must-be-at-least-256-bits-long-for-hs256!!";

    private final JwtService jwtService = new JwtService(SECRET, 3_600_000L);

    @Test
    @DisplayName("extractPermissions returns an empty set (not NPE) for a token with no permissions claim")
    void extractPermissions_noClaimAtAll_returnsEmptySet() {
        String tokenWithoutPermissionsClaim = tokenWithoutPermissionsClaim();

        Set<String> permissions = jwtService.extractPermissions(tokenWithoutPermissionsClaim);

        assertThat(permissions).isEmpty();
    }

    @Test
    @DisplayName("extractPermissions still returns the real set for a normal token")
    void extractPermissions_normalToken_returnsConfiguredPermissions() {
        String token = jwtService.generateToken(
                UUID.randomUUID(), UUID.randomUUID(), "user@example.com", "Jane", "Doe",
                Set.of("INVOICE_READ", "INVOICE_CREATE"));

        Set<String> permissions = jwtService.extractPermissions(token);

        assertThat(permissions).containsExactlyInAnyOrder("INVOICE_READ", "INVOICE_CREATE");
    }

    @Test
    @DisplayName("isImpersonation is true for an impersonation-shaped token")
    void isImpersonation_impersonationToken_returnsTrue() {
        assertThat(jwtService.isImpersonation(tokenWithoutPermissionsClaim())).isTrue();
    }

    @Test
    @DisplayName("isImpersonation is false for a normal user token")
    void isImpersonation_normalToken_returnsFalse() {
        String token = jwtService.generateToken(
                UUID.randomUUID(), UUID.randomUUID(), "user@example.com", "Jane", "Doe",
                Set.of("INVOICE_READ"));

        assertThat(jwtService.isImpersonation(token)).isFalse();
    }

    @Test
    @DisplayName("a user with hundreds of permissions gets a token that fits in a request header")
    void largePermissionSet_staysSmallAndRoundTrips() {
        Set<String> many = new java.util.HashSet<>();
        for (String m : new String[]{"CLINIC", "HR", "ACCOUNTING", "INVENTORY", "CRM", "INVOICE"})
            for (String g : new String[]{"PATIENT", "NOTES", "CONSULTATION", "NURSE", "PRESCRIPTION", "RESULT", "BILL", "CLAIM", "APPOINTMENT", "CONTENT", "TASK", "GROWTH"})
                for (String v : new String[]{"READ", "CREATE", "UPDATE", "DELETE", "SIGN", "VOID", "EXPORT", "MANAGE"})
                    many.add(m + "_" + g + "_" + v);
        String token = jwtService.generateToken(UUID.randomUUID(), UUID.randomUUID(), "user@example.com", "Jane", "Doe", many);

        assertThat(token.length()).isLessThan(4000);
        assertThat(jwtService.extractPermissions(token)).isEqualTo(many);
    }

    @Test
    @DisplayName("a token issued before the packed claim still yields its plain permission list")
    void oldPlainClaim_stillRead() {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        String old = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("tenantId", UUID.randomUUID().toString())
                .claim("permissions", java.util.List.of("INVOICE_READ", "CLINIC_READ"))
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 900_000L))
                .signWith(key)
                .compact();

        assertThat(jwtService.extractPermissions(old)).containsExactlyInAnyOrder("INVOICE_READ", "CLINIC_READ");
    }

    /** Same claim shape as AdminAuthService.generateImpersonationToken() — no "permissions" claim. */
    @Test
    @DisplayName("a guard session token may not act as a company user; a normal token may")
    void guardTokenIsNotATenantToken() {
        String guard = io.jsonwebtoken.Jwts.builder().subject(UUID.randomUUID().toString())
                .claim("role", "GUARD").claim("tenantId", UUID.randomUUID().toString())
                .claim("authorities", java.util.List.of("SECURITY_GUARD"))
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        assertThat(jwtService.extractRole(guard)).isEqualTo("GUARD");
        assertThat(jwtService.mayActAsTenantUser(guard)).isFalse();
        String user = jwtService.generateToken(UUID.randomUUID(), UUID.randomUUID(), "u@example.com", "J", "D", Set.of("INVOICE_READ"));
        assertThat(jwtService.mayActAsTenantUser(user)).isTrue();
    }

    private String tokenWithoutPermissionsClaim() {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject("IMPERSONATION")
                .claim("tenantId", UUID.randomUUID().toString())
                .claim("role", "IMPERSONATION")
                .claim("readOnly", true)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 900_000L))
                .signWith(key)
                .compact();
    }

    @Test
    void theTokenCarriesTheVersionAndTheMomentOfTheRights() {
        String token = jwtService.generateToken(UUID.randomUUID(), UUID.randomUUID(), "a@b.co", "A", "B", Set.of("FUEL_READ"), 7, 1_800_000_000_123_456L);
        assertThat(jwtService.extractAccessVersion(token)).isEqualTo(7);
        assertThat(jwtService.extractRightsAt(token)).isEqualTo(1_800_000_000_123_456L);
        assertThat(jwtService.extractPermissions(token)).containsExactly("FUEL_READ");
    }

    @Test
    @DisplayName("A token of the web says so, one from before says nothing, and one of an app carries the app, the phone and no address")
    void audience() {
        String web = jwtService.generateToken(UUID.randomUUID(), UUID.randomUUID(), "a@example.com", "A", "B", Set.of("INVOICE_READ"));
        assertThat(jwtService.extractAudience(web)).isEqualTo("web");
        assertThat(jwtService.extractAudience(tokenWithoutPermissionsClaim())).isNull();

        var who = new za.co.handyflow.platform.shared.WorkerToken("fuel-driver", UUID.randomUUID(), UUID.randomUUID(), true);
        UUID person = UUID.randomUUID(), tenant = UUID.randomUUID();
        String app = jwtService.generateWorkerToken(person, tenant, "Sipho", "Dlamini", Set.of("FUEL_DRIVER"), 3, 7L, who);
        assertThat(jwtService.isTokenValid(app)).isTrue();
        assertThat(jwtService.extractAudience(app)).isEqualTo("app:fuel-driver");
        assertThat(jwtService.extractWorker(app)).isEqualTo(who);
        assertThat(jwtService.extractUserId(app)).isEqualTo(person.toString());
        assertThat(jwtService.extractTenantId(app)).isEqualTo(tenant.toString());
        assertThat(jwtService.extractPermissions(app)).containsExactly("FUEL_DRIVER");
        assertThat(jwtService.extractAccessVersion(app)).isEqualTo(3);
        assertThat(jwtService.isImpersonation(app)).isFalse();
    }
}
