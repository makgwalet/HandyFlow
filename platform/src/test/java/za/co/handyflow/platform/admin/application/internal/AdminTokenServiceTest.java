package za.co.handyflow.platform.admin.application.internal;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.admin.domain.model.AdminAuthority;
import za.co.handyflow.platform.admin.domain.model.AdminUser;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminTokenServiceTest {

    static final String ADMIN_SECRET = "admin-test-secret-that-is-at-least-32-bytes-long";
    static final String COMPANY_SECRET = "company-test-secret-that-is-at-least-32-bytes-long";

    final AdminTokenService tokens = new AdminTokenService(ADMIN_SECRET, COMPANY_SECRET);

    @Test void theTwoSecretsMustDiffer() {
        assertThatThrownBy(() -> new AdminTokenService(ADMIN_SECRET, ADMIN_SECRET)).isInstanceOf(IllegalStateException.class);
    }

    @Test void aFullTokenCarriesTheRealRole() {
        AdminUser u = AdminUser.create("s@handyflow.co.za", "x", "Sipho", "SUPPORT");
        var s = tokens.read(tokens.authenticated(u).token()).orElseThrow();
        assertThat(s.role()).isEqualTo("SUPPORT");
        assertThat(s.adminId()).isEqualTo(u.getId());
        assertThat(s.authorities()).contains(AdminAuthority.ADMIN_TENANT_READ).doesNotContain(AdminAuthority.ADMIN_PRICING_MANAGE);
    }

    @Test void aStepTokenAllowsOnlyItsStep() {
        UUID id = UUID.randomUUID();
        assertThat(tokens.read(tokens.partial(id).token()).orElseThrow().authorities()).containsExactly(AdminAuthority.ADMIN_TWO_FACTOR_PENDING);
        assertThat(tokens.read(tokens.passwordChange(id).token()).orElseThrow().authorities()).containsExactly(AdminAuthority.ADMIN_PASSWORD_CHANGE_PENDING);
    }

    @Test void aPartialTokenDoesNotShowTheAdminId() {
        UUID id = UUID.randomUUID();
        String token = tokens.partial(id).token();
        for (String part : token.split("\\.")) {
            assertThat(new String(Base64.getUrlDecoder().decode(part), StandardCharsets.ISO_8859_1)).doesNotContain(id.toString());
        }
    }

    @Test void companyTokensAndRubbishAreNotAdminTokens() {
        String forged = Jwts.builder().subject(UUID.randomUUID().toString()).claim("state", "AUTHENTICATED").claim("role", "SUPERADMIN")
                .expiration(new Date(System.currentTimeMillis() + 60_000)).signWith(Keys.hmacShaKeyFor(COMPANY_SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        assertThat(tokens.read(forged)).isEmpty();
        for (String t : new String[]{null, "", "x", "a.b.c", "a.b.c.d.e"}) assertThat(tokens.read(t)).isEmpty();
    }

    @Test void aSignedTokenCannotClaimToBeAStep() {
        String odd = Jwts.builder().subject(UUID.randomUUID().toString()).claim("state", "PARTIAL")
                .expiration(new Date(System.currentTimeMillis() + 60_000)).signWith(Keys.hmacShaKeyFor(ADMIN_SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        assertThat(tokens.read(odd)).isEmpty();
    }
}
