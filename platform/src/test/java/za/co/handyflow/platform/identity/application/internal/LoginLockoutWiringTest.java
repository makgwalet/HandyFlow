package za.co.handyflow.platform.identity.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Pins that the lockout is off by default, runs before and after the password check, never reveals whether an account exists, and logs no address. */
class LoginLockoutWiringTest {
    private static String id(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/identity/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test
    void offByDefaultInCodeAndYaml() throws Exception {
        String s = id("application/internal/LoginLockoutService.java");
        assertThat(s.contains("${handyflow.auth.lockout.max-attempts:0}")).isTrue();
        assertThat(count(s, "if (!enabled(tenantId)) return 0;") == 1 && count(s, "if (cfg.attempts() <= 0) return 0;") == 1 && count(s, "if (!enabled(tenantId)) return;") == 1).isTrue();
        assertThat(s.contains("ts(now.minusSeconds(86400))")).isTrue();
        String y = Files.readString(Path.of("src/main/resources/application.yaml"));
        assertThat(y.contains("max-attempts: ${AUTH_LOCKOUT_MAX_ATTEMPTS:0}")).isTrue();
    }

    @Test
    void everyCallRunsInItsOwnTransactionSoAWrongPasswordIsRemembered() throws Exception {
        String s = id("application/internal/LoginLockoutService.java");
        assertThat(count(s, "@Transactional(propagation = Propagation.REQUIRES_NEW") == 5).isTrue();
        assertThat(s.contains("FOR UPDATE")).isTrue();
    }

    @Test
    void theLoginChecksTheLockBeforeThePasswordAndCountsUnknownAddressesToo() throws Exception {
        String a = id("application/internal/AuthService.java");
        int lockCheck = a.indexOf("lockout.minutesLeft(tenant.getTenantId(), request.email())");
        int lookup = a.indexOf(".findByEmailAndTenantId(request.email(), tenant.getTenantId())");
        int matches = a.indexOf("passwordEncoder.matches(request.password(), user.getPasswordHash())");
        assertThat(lockCheck > 0 && lockCheck < lookup && lookup < matches).isTrue();
        assertThat(a.contains("if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {")).isTrue();
        assertThat(a.contains("lockout.failed(tenant.getTenantId(), request.email())")).isTrue();
        assertThat(a.contains("if (lockoutOn) lockout.succeeded(tenant.getTenantId(), request.email());")).isTrue();
        assertThat(count(a, "if (wait > 0) throw loginLocked(wait);") == 2).isTrue();
        assertThat(a.contains("boolean lockoutOn = lockout != null && lockout.enabled(tenant.getTenantId());")).isTrue();
        assertThat(a.contains("HttpStatus.TOO_MANY_REQUESTS, \"LOGIN_LOCKED\"")).isTrue();
        assertThat(count(a, "\"Invalid email or password\"") == 1).isTrue();
    }

    @Test
    void theLockedAnswerIsTheSameForKnownAndUnknownAddresses() throws Exception {
        String a = id("application/internal/AuthService.java");
        // The lock check does not look at whether the user exists: it comes before the user lookup.
        assertThat(a.indexOf("lockout.minutesLeft(") < a.indexOf(".findByEmailAndTenantId(request.email()")).isTrue();
    }

    @Test
    void nothingSensitiveIsLogged() throws Exception {
        String s = id("application/internal/LoginLockoutService.java");
        int i = s.indexOf("log.warn(");
        String line = s.substring(i, s.indexOf(");", i));
        assertThat(line.contains("email") || line.contains("key") || line.contains("request")).isFalse();
        assertThat(line.contains("left, tenantId")).isTrue();
        assertThat(s.contains("log.info") || s.contains("log.debug")).isFalse();
    }

    @Test
    void theTableKeepsNoPasswordOrToken() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1467__login_lockouts.sql"));
        String code = String.join("\n", java.util.Arrays.stream(m.split("\n")).filter(l -> !l.trim().startsWith("--")).toList()).toLowerCase();
        assertThat(code.contains("password") || code.contains("token")).isFalse();
        assertThat(m.contains("PRIMARY KEY (tenant_id, email_key)")).isTrue();
    }

    @Test
    void aPasswordResetEndsThePauseAfterTheNewPasswordIsSavedAndCannotUndoTheReset() throws Exception {
        String r = id("application/internal/PasswordResetService.java");
        int save = r.indexOf("userRepository.save(user);");
        int used = r.indexOf("prt.markUsed();");
        int clear = r.indexOf("lockout.succeeded(prt.getTenantId(), user.getEmail())");
        assertThat(save > 0 && used > save && clear > used).isTrue();
        assertThat(r.contains("if (lockout != null) {")).isTrue();
        assertThat(r.contains("catch (RuntimeException e) { log.warn(\"Sign-in pause could not be cleared after a password reset ({})\", e.getClass().getSimpleName()); }")).isTrue();
        assertThat(r.contains("required = false)\n    private LoginLockoutService               lockout;")).isTrue();
    }
}
