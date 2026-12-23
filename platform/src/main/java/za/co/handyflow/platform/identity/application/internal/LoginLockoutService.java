package za.co.handyflow.platform.identity.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.domain.model.LoginLockoutRules;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Remembers wrong passwords per company and e-mail address and says when a sign-in must wait. Every call runs in its own transaction, so a wrong password
 * is remembered even though the sign-in then fails. The address is kept for any e-mail typed, known or not, so the answer never shows whether an account
 * exists. Nothing here is logged with the address or the password. Always on (0955): the platform limits are in {@link LoginLockoutRules}; a stored or configured number outside them is brought inside.
 */
@Service
@Slf4j
public class LoginLockoutService {

    private final JdbcTemplate jdbc;
    private final int attempts;
    private final int minutes;

    public LoginLockoutService(JdbcTemplate jdbc,
                               @Value("${handyflow.auth.lockout.max-attempts:5}") int attempts,
                               @Value("${handyflow.auth.lockout.minutes:15}") int minutes) {
        this.jdbc = jdbc;
        this.attempts = LoginLockoutRules.attempts(attempts);
        this.minutes = LoginLockoutRules.minutes(minutes);
    }

    public boolean enabled() { return attempts > 0; }

    /** The numbers that apply to one company: its own when it has set them, otherwise the server's. */
    public record Setting(int attempts, int minutes) {}

    public Setting defaults() { return new Setting(attempts, minutes); }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Setting effective(UUID tenantId) {
        return jdbc.query("SELECT max_attempts, minutes FROM login_lockout_settings WHERE tenant_id = ?",
                rs -> rs.next() ? new Setting(LoginLockoutRules.attempts(rs.getInt(1)), LoginLockoutRules.minutes(rs.getInt(2))) : defaults(), tenantId);
    }

    public boolean enabled(UUID tenantId) { return effective(tenantId).attempts() > 0; }

    /** Minutes this sign-in must still wait, or 0 when it may be tried. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public int minutesLeft(UUID tenantId, String email) {
        if (!enabled(tenantId)) return 0;
        return LoginLockoutRules.minutesLeft(read(tenantId, LoginLockoutRules.key(email)), Instant.now());
    }

    /** One more wrong password. Returns the minutes to wait if this one locked the sign-in, otherwise 0. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int failed(UUID tenantId, String email) {
        Setting cfg = effective(tenantId);
        if (cfg.attempts() <= 0) return 0;
        String key = LoginLockoutRules.key(email);
        Instant now = Instant.now();
        jdbc.update("INSERT INTO login_lockouts (tenant_id, email_key) VALUES (?, ?) ON CONFLICT DO NOTHING", tenantId, key);
        jdbc.queryForList("SELECT 1 FROM login_lockouts WHERE tenant_id = ? AND email_key = ? FOR UPDATE", tenantId, key);
        LoginLockoutRules.State next = LoginLockoutRules.onFailure(read(tenantId, key), now, cfg.attempts(), cfg.minutes());
        jdbc.update("UPDATE login_lockouts SET failed_count = ?, window_started_at = ?, locked_until = ?, updated_at = ? WHERE tenant_id = ? AND email_key = ?",
                next.failed(), ts(next.windowStart()), ts(next.lockedUntil()), ts(now), tenantId, key);
        // Rows for addresses that were typed once and left alone do not pile up: idle for a day and not locked.
        jdbc.update("DELETE FROM login_lockouts WHERE updated_at < ? AND (locked_until IS NULL OR locked_until < ?)", ts(now.minusSeconds(86400)), ts(now));
        int left = LoginLockoutRules.minutesLeft(next, now);
        if (left > 0) log.warn("Sign-in locked for {} minutes after repeated wrong passwords tenant={}", left, tenantId);
        return left;
    }

    /** A correct sign-in: the count starts again. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void succeeded(UUID tenantId, String email) {
        if (!enabled(tenantId)) return;
        jdbc.update("DELETE FROM login_lockouts WHERE tenant_id = ? AND email_key = ?", tenantId, LoginLockoutRules.key(email));
    }

    /** An administrator lifts the pause now. Returns the minutes that were still left (0 when it was not paused). Works even if the pause has since been switched off. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int clear(UUID tenantId, String email) {
        String key = LoginLockoutRules.key(email);
        int left = LoginLockoutRules.minutesLeft(read(tenantId, key), Instant.now());
        jdbc.update("DELETE FROM login_lockouts WHERE tenant_id = ? AND email_key = ?", tenantId, key);
        return left;
    }

    private LoginLockoutRules.State read(UUID tenantId, String key) {
        return jdbc.query("SELECT failed_count, window_started_at, locked_until FROM login_lockouts WHERE tenant_id = ? AND email_key = ?",
                rs -> rs.next() ? new LoginLockoutRules.State(rs.getInt(1),
                        rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant(), rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant())
                        : LoginLockoutRules.State.NONE, tenantId, key);
    }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
}
