package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** PLT-01: a guard session token must never authenticate as a company user. */
class TokenKindsTest {
    @Test @DisplayName("a guard token may not act as a company user")
    void guardIsRefused() { assertThat(TokenKinds.mayActAsTenantUser("GUARD")).isFalse(); }

    @Test @DisplayName("ordinary and impersonation tokens still may")
    void othersStillWork() {
        assertThat(TokenKinds.mayActAsTenantUser(null)).isTrue();
        assertThat(TokenKinds.mayActAsTenantUser("")).isTrue();
        assertThat(TokenKinds.mayActAsTenantUser("IMPERSONATION")).isTrue();
    }

    @Test @DisplayName("the check is exact: a lower-case or padded role is not the guard role, and is not treated as one by accident")
    void exact() { assertThat(TokenKinds.mayActAsTenantUser("guard")).isTrue(); assertThat(TokenKinds.mayActAsTenantUser(" GUARD")).isTrue(); }
}
