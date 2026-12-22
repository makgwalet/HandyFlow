package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.domain.model.LoginLockoutRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A company's own sign-in pause numbers. With none saved the server's setting applies (off unless the owner set it). Every change is kept with who and why.
 * Only numbers and reasons are held here: nothing secret and no address.
 */
@Service
@RequiredArgsConstructor
public class LoginLockoutSettingsService {

    private final JdbcTemplate jdbc;
    private final LoginLockoutService lockout;

    public record Event(String action, Integer oldAttempts, Integer oldMinutes, Integer newAttempts, Integer newMinutes, String reason, OffsetDateTime at) {}
    public record Own(int attempts, int minutes) {}
    public record View(Own own, int effectiveAttempts, int effectiveMinutes, int defaultAttempts, int defaultMinutes, boolean on, List<Event> history) {}
    public record Request(Integer attempts, Integer minutes, String reason) {}
    public record Reset(String reason) {}

    @Transactional(readOnly = true)
    public View view(TenantId tenantId) {
        Own own = own(tenantId.getValue());
        var def = lockout.defaults();
        int attempts = own == null ? def.attempts() : own.attempts(), minutes = own == null ? def.minutes() : own.minutes();
        List<Event> history = jdbc.query("""
                SELECT action, old_attempts, old_minutes, new_attempts, new_minutes, reason, changed_at
                FROM login_lockout_settings_history WHERE tenant_id = ? ORDER BY changed_at DESC LIMIT 20
                """, (rs, i) -> new Event(rs.getString(1), (Integer) rs.getObject(2), (Integer) rs.getObject(3), (Integer) rs.getObject(4), (Integer) rs.getObject(5),
                rs.getString(6), rs.getObject(7, OffsetDateTime.class)), tenantId.getValue());
        return new View(own, attempts, minutes, def.attempts(), def.minutes(), attempts > 0, history);
    }

    @Transactional
    public View save(TenantId tenantId, UUID actor, Request r) {
        String bad = LoginLockoutRules.settingProblem(r.attempts(), r.minutes(), r.reason());
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "INVALID_LOCKOUT_SETTING");
        Own before = own(tenantId.getValue());
        jdbc.update("""
                INSERT INTO login_lockout_settings (tenant_id, max_attempts, minutes, set_by, set_at) VALUES (?, ?, ?, ?, NOW())
                ON CONFLICT (tenant_id) DO UPDATE SET max_attempts = EXCLUDED.max_attempts, minutes = EXCLUDED.minutes, set_by = EXCLUDED.set_by, set_at = NOW()
                """, tenantId.getValue(), r.attempts(), r.minutes(), actor);
        history(tenantId, "SET", before, new Own(r.attempts(), r.minutes()), r.reason().trim(), actor);
        return view(tenantId);
    }

    @Transactional
    public View useServerSetting(TenantId tenantId, UUID actor, Reset r) {
        String bad = LoginLockoutRules.reasonProblem(r == null ? null : r.reason());
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "INVALID_LOCKOUT_SETTING");
        Own before = own(tenantId.getValue());
        if (before == null) return view(tenantId);
        jdbc.update("DELETE FROM login_lockout_settings WHERE tenant_id = ?", tenantId.getValue());
        history(tenantId, "DEFAULTS", before, null, r.reason().trim(), actor);
        return view(tenantId);
    }

    private Own own(UUID tenantId) {
        return jdbc.query("SELECT max_attempts, minutes FROM login_lockout_settings WHERE tenant_id = ?", rs -> rs.next() ? new Own(rs.getInt(1), rs.getInt(2)) : null, tenantId);
    }

    private void history(TenantId tenantId, String action, Own before, Own after, String reason, UUID actor) {
        jdbc.update("""
                INSERT INTO login_lockout_settings_history (tenant_id, action, old_attempts, old_minutes, new_attempts, new_minutes, reason, changed_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId.getValue(), action, before == null ? null : before.attempts(), before == null ? null : before.minutes(),
                after == null ? null : after.attempts(), after == null ? null : after.minutes(), reason, actor);
    }
}
