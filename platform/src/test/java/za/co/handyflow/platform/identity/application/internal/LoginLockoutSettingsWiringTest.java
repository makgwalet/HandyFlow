package za.co.handyflow.platform.identity.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** A company's own sign-in pause numbers: who may set them, that they stay inside the company, are checked and kept with a reason, and hold nothing secret. */
class LoginLockoutSettingsWiringTest {
    private static String id(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/identity/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test void onlyThoseWithTheSettingsRightMayReadOrChangeAndNothingIsCached() throws Exception {
        String c = id("api/LoginLockoutSettingsController.java");
        assertThat(count(c, "@PreAuthorize(\"hasAuthority('SETTINGS_MANAGE')\")") == 3).isTrue();
        assertThat(count(c, "\"Cache-Control\", \"no-store\"") == 3).isTrue();
        assertThat(c.contains("isAuthenticated()")).isFalse();
        assertThat(c.contains("/api/v1/identity/signin-lockout")).isTrue();
    }

    @Test void theNumbersAreCheckedAndEveryChangeIsKeptWithWhoAndWhy() throws Exception {
        String s = id("application/internal/LoginLockoutSettingsService.java");
        assertThat(s.contains("LoginLockoutRules.settingProblem(r.attempts(), r.minutes(), r.reason())")).isTrue();
        assertThat(s.contains("LoginLockoutRules.reasonProblem(r == null ? null : r.reason())")).isTrue();
        assertThat(count(s, "history(tenantId, ") == 2).isTrue();
        assertThat(s.contains("history(tenantId, \"SET\", before, new Own(r.attempts(), r.minutes()), r.reason().trim(), actor);")).isTrue();
        assertThat(s.contains("history(tenantId, \"DEFAULTS\", before, null, r.reason().trim(), actor);")).isTrue();
        assertThat(count(s, "if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, \"INVALID_LOCKOUT_SETTING\");") == 2).isTrue();
        assertThat(s.contains("if (before == null) return view(tenantId);")).isTrue();
        assertThat(count(s, "WHERE tenant_id = ?") == 3).isTrue();
        assertThat(s.contains("ON CONFLICT (tenant_id) DO UPDATE")).isTrue();
        assertThat(s.contains("ORDER BY changed_at DESC LIMIT 20")).isTrue();
        assertThat(s.contains("log.")).isFalse();
        assertThat(s.toLowerCase().contains("password") || s.toLowerCase().contains("token") || s.toLowerCase().contains("email_key")).isFalse();
    }

    @Test void theSignInUsesTheCompanysNumbersAndKeepsTheServersAsTheDefault() throws Exception {
        String l = id("application/internal/LoginLockoutService.java");
        assertThat(l.contains("SELECT max_attempts, minutes FROM login_lockout_settings WHERE tenant_id = ?")).isTrue();
        assertThat(l.contains(": defaults(), tenantId)")).isTrue();
        assertThat(l.contains("LoginLockoutRules.onFailure(read(tenantId, key), now, cfg.attempts(), cfg.minutes())")).isTrue();
        assertThat(l.contains("LoginLockoutRules.attempts(rs.getInt(1))") && l.contains("LoginLockoutRules.minutes(rs.getInt(2))")).isTrue();
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1469__login_lockout_settings.sql"));
        assertThat(m.contains("max_attempts = 0 OR (max_attempts >= 3 AND max_attempts <= 50)")).isTrue();
        assertThat(m.contains("minutes >= 1 AND minutes <= 1440")).isTrue();
        assertThat(m.contains("length(btrim(reason)) >= 5")).isTrue();
        assertThat(m.contains("BEFORE UPDATE OR DELETE ON login_lockout_settings_history")).isTrue();
        assertThat(m.toLowerCase().contains("password_hash") || m.toLowerCase().contains("token ") || m.toLowerCase().contains("email_key")).isFalse();
    }

    @Test void theDatabaseRefusesOffAndNumbersOutsideThePlatformLimits() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1484__signin_pause_platform_limits.sql"));
        assertThat(m.contains("CHECK (max_attempts >= 3 AND max_attempts <= 10)")).isTrue();
        assertThat(m.contains("CHECK (minutes >= 5 AND minutes <= 1440)")).isTrue();
        assertThat(m.contains("max_attempts = 0")).isFalse();
        assertThat(m.contains("'FLOOR'")).isTrue();
        assertThat(m.indexOf("INSERT INTO login_lockout_settings_history") < m.indexOf("UPDATE login_lockout_settings")).isTrue();
        assertThat(m.indexOf("UPDATE login_lockout_settings") < m.indexOf("ADD CONSTRAINT chk_login_lockout_attempts")).isTrue();
        assertThat(m.toLowerCase().contains("delete from")).isFalse();
    }

    @Test void theServerBringsAStoredNumberInsideTheLimitsAndHasNoOffSwitch() throws Exception {
        String r = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/identity/domain/model/LoginLockoutRules.java"));
        assertThat(r.contains("MIN_ATTEMPTS = 3, MAX_ATTEMPTS = 10, DEFAULT_ATTEMPTS = 5")).isTrue();
        assertThat(r.contains("MIN_MINUTES = 5")).isTrue();
        assertThat(r.contains("(0 (off)") || r.contains("0 (off)")).isFalse();
        String l = id("application/internal/LoginLockoutService.java");
        assertThat(l.contains("LoginLockoutRules.attempts(rs.getInt(1))")).isTrue();
    }
}
