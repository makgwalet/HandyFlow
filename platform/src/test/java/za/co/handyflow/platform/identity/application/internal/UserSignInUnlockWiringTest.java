package za.co.handyflow.platform.identity.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The administrator's "unlock sign-in": who may use it, that it stays inside the company, and that nothing secret is logged or recorded. */
class UserSignInUnlockWiringTest {
    private static String id(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/identity/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test void onlyThoseWhoMayEditUsersCanUnlockAndTheAnswerIsNotCached() throws Exception {
        String c = id("api/UserController.java");
        int at = c.indexOf("@PostMapping(\"/users/{id}/unlock-signin\")");
        assertThat(at > 0).isTrue();
        String block = c.substring(at, c.indexOf("@PostMapping(\"/users/{id}/deactivate\")"));
        assertThat(block.contains("@PreAuthorize(\"hasAuthority('USER_UPDATE')\")")).isTrue();
        assertThat(block.contains("\"Cache-Control\", \"no-store\"")).isTrue();
        assertThat(block.contains("TenantContext.getTenantIdAsObject()")).isTrue();
    }

    @Test void theUserIsLookedUpInsideTheCompanyAndTheActionIsRecordedWithoutSecrets() throws Exception {
        String s = id("application/internal/UserManagementService.java");
        String m = s.substring(s.indexOf("public int unlockSignIn("), s.indexOf("public UserResponse setUserStatus("));
        assertThat(m.contains("findUserInTenant(tenantId, userId)")).isTrue();
        assertThat(m.contains("signInLockout.clear(tenantId.getValue(), user.getEmail())")).isTrue();
        assertThat(m.contains("\"USER_SIGNIN_UNLOCKED\"")).isTrue();
        assertThat(m.contains("signInLockout == null ? 0")).isTrue();
        assertThat(m.contains("log.")).isFalse();
        assertThat(m.toLowerCase().contains("password") || m.toLowerCase().contains("token")).isFalse();
        assertThat(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private LoginLockoutService signInLockout;")).isTrue();
    }

    @Test void clearingDeletesOnlyThisCompanysRowAndWorksEvenWhenThePauseIsSwitchedOff() throws Exception {
        String l = id("application/internal/LoginLockoutService.java");
        String m = l.substring(l.indexOf("public int clear("), l.indexOf("private LoginLockoutRules.State read("));
        assertThat(m.contains("DELETE FROM login_lockouts WHERE tenant_id = ? AND email_key = ?")).isTrue();
        assertThat(m.contains("LoginLockoutRules.key(email)")).isTrue();
        assertThat(m.contains("enabled()")).isFalse();
        assertThat(m.contains("log.")).isFalse();
        assertThat(count(l, "@Transactional(propagation = Propagation.REQUIRES_NEW)") == 3).isTrue();
    }
}
