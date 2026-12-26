package za.co.handyflow.platform.identity.mfa;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.domain.model.UserInvitation;
import za.co.handyflow.platform.shared.FieldEncryptionService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.Totp;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Two-step sign-in for customers: an authenticator app, and ten recovery codes that work once each.
 * <p>
 * It is required for whoever holds a right marked permissions.needs_second_factor (managing access; paying, approving or posting money), from
 * handyflow.mfa.grace-days after their first sign-in with such a right. The owner chose 14 days on 26 December 2026. An empty setting asks nobody.
 * Everyone else may switch it on.
 * <p>
 * Every method that counts or uses something up runs in its own transaction, because the sign-in around it may fail or be read-only.
 */
@Slf4j
@Service
public class MfaService {

    /** @param due from when a code is asked for; null when it is on, not required, or no number of days was chosen */
    public record Status(boolean on, boolean required, Instant due, int recoveryCodesLeft) {}

    public record Setup(String secret, String uri) {}

    public enum Kind { CODE, SETUP }

    public record Challenge(UUID tenantId, UUID userId, Kind kind) {}

    private record Row(Instant graceStarted, String pending, String secret, long lastStep, int failed, Instant lockedUntil) {
        static final Row NONE = new Row(null, null, null, 0, 0, null);
    }

    private final JdbcTemplate jdbc;
    private final FieldEncryptionService encryption;
    private final Integer graceDays;

    public MfaService(JdbcTemplate jdbc, FieldEncryptionService encryption, @Value("${handyflow.mfa.grace-days:14}") Integer graceDays) {
        this.jdbc = jdbc;
        this.encryption = encryption;
        this.graceDays = graceDays;
    }

    // ── Who needs it ─────────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public boolean required(Collection<String> permissions) {
        if (permissions == null || permissions.isEmpty()) return false;
        Set<String> marked = Set.copyOf(jdbc.queryForList("SELECT name FROM permissions WHERE needs_second_factor", String.class));
        return permissions.stream().anyMatch(marked::contains);
    }

    @Transactional(readOnly = true)
    public Status status(UUID userId, Collection<String> permissions) {
        Row r = row(userId);
        boolean on = r.secret() != null, required = required(permissions);
        Integer left = on ? jdbc.queryForObject("SELECT count(*)::int FROM user_mfa_recovery_codes WHERE user_id = ? AND used_at IS NULL", Integer.class, userId) : Integer.valueOf(0);
        return new Status(on, required, on || !required ? null : MfaRules.due(r.graceStarted(), graceDays), left == null ? 0 : left);
    }

    /** What stands between a right password and a session: nothing (null), a code, or setting it up first. Starts the grace period the first time it matters. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Kind needed(UUID tenantId, UUID userId, Collection<String> permissions, Instant now) {
        Row r = row(userId);
        if (r.secret() != null) return Kind.CODE;
        if (!required(permissions)) return null;
        if (r.graceStarted() == null) {
            jdbc.update("INSERT INTO user_mfa (user_id, tenant_id, grace_started_at) VALUES (?, ?, ?) ON CONFLICT (user_id) DO UPDATE SET grace_started_at = COALESCE(user_mfa.grace_started_at, EXCLUDED.grace_started_at)", userId, tenantId, ts(now));
            r = row(userId);
        }
        Instant due = MfaRules.due(r.graceStarted(), graceDays);
        return due != null && !now.isBefore(due) ? Kind.SETUP : null;
    }

    // ── Between the password and the code ────────────────────────────────────────────────────────────────────────────

    /** @return a secret for the browser to send back with the code. Only its hash is kept. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String challenge(UUID tenantId, UUID userId, Kind kind, Instant now) {
        String token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
        jdbc.update("DELETE FROM mfa_challenges WHERE expires_at < ?", ts(now.minus(Duration.ofDays(1))));
        jdbc.update("INSERT INTO mfa_challenges (token_hash, tenant_id, user_id, kind, expires_at) VALUES (?, ?, ?, ?, ?)", UserInvitation.hashToken(token), tenantId, userId, kind.name(), ts(now.plus(MfaRules.CHALLENGE)));
        return token;
    }

    @Transactional(readOnly = true)
    public Challenge open(String token, Kind kind, Instant now) {
        return jdbc.query("SELECT tenant_id, user_id FROM mfa_challenges WHERE token_hash = ? AND kind = ? AND used_at IS NULL AND expires_at > ?",
                (rs, i) -> new Challenge(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), kind), UserInvitation.hashToken(token == null ? "" : token), kind.name(), ts(now)).stream().findFirst().orElseThrow(MfaService::startAgain);
    }

    /** Uses the challenge up. Two answers at the same moment give one session. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void close(String token, Instant now) {
        if (jdbc.update("UPDATE mfa_challenges SET used_at = ? WHERE token_hash = ? AND used_at IS NULL", ts(now), UserInvitation.hashToken(token)) == 0) throw startAgain();
    }

    // ── Codes ────────────────────────────────────────────────────────────────────────────────────────────────────────

    /** Accepts a code of the app or a recovery code, each only once. Five wrong ones in a row pause it for 15 minutes; the count is kept although this throws. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = HandyFlowException.class)
    public void check(UUID userId, String code, Instant now) {
        jdbc.queryForList("SELECT 1 FROM user_mfa WHERE user_id = ? FOR UPDATE", Integer.class, userId);
        Row r = row(userId);
        if (r.secret() == null) throw new HandyFlowException("Two-step sign-in is not on.", HttpStatus.CONFLICT, "MFA_NOT_ON");
        refuseWhilePaused(r, now);
        if (MfaRules.fromApp(code)) {
            long step = Totp.step(encryption.decrypt(r.secret()), code.replaceAll("\\s", ""), now);
            if (step > r.lastStep()) {
                jdbc.update("UPDATE user_mfa SET last_step = ?, failed_count = 0, locked_until = NULL WHERE user_id = ?", step, userId);
                return;
            }
        } else if (jdbc.update("UPDATE user_mfa_recovery_codes SET used_at = ? WHERE user_id = ? AND code_hash = ? AND used_at IS NULL", ts(now), userId, UserInvitation.hashToken(MfaRules.plain(code))) == 1) {
            jdbc.update("UPDATE user_mfa SET failed_count = 0, locked_until = NULL WHERE user_id = ?", userId);
            log.info("A recovery code was used by user={}", userId);
            return;
        }
        throw wrong(userId, r, now);
    }

    private HandyFlowException wrong(UUID userId, Row r, Instant now) {
        boolean pause = r.failed() + 1 >= MfaRules.ATTEMPTS;
        jdbc.update("UPDATE user_mfa SET failed_count = ?, locked_until = ? WHERE user_id = ?", pause ? 0 : r.failed() + 1, pause ? ts(now.plus(MfaRules.PAUSE)) : null, userId);
        if (pause) {
            log.warn("Two-step sign-in paused after repeated wrong codes user={}", userId);
            return paused(MfaRules.PAUSE.toMinutes());
        }
        return new HandyFlowException("That code is not right, or it was used before. Wait for the next one and try again.", HttpStatus.UNPROCESSABLE_ENTITY, "MFA_CODE_WRONG");
    }

    private static void refuseWhilePaused(Row r, Instant now) {
        if (r.lockedUntil() != null && now.isBefore(r.lockedUntil())) throw paused(Duration.between(now, r.lockedUntil()).toMinutes() + 1);
    }

    // ── Switching it on and off ──────────────────────────────────────────────────────────────────────────────────────

    /**
     * A new secret that does nothing until {@link #confirm} proves that the app has it.
     *
     * @param replace true to move to another phone: the old one keeps working until then. The caller has checked a code first
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Setup begin(UUID tenantId, UUID userId, String email, boolean replace) {
        String secret = Totp.newSecret();
        int n = jdbc.update("INSERT INTO user_mfa (user_id, tenant_id, pending_secret) VALUES (?, ?, ?) ON CONFLICT (user_id) DO UPDATE SET pending_secret = EXCLUDED.pending_secret WHERE user_mfa.secret IS NULL OR ?",
                userId, tenantId, encryption.encrypt(secret), replace);
        if (n == 0) throw alreadyOn();
        return new Setup(secret, Totp.uri("HandyFlow", email, secret));
    }

    /** @return the recovery codes, shown this once */
    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = HandyFlowException.class)
    public List<String> confirm(UUID userId, String code, Instant now) {
        jdbc.queryForList("SELECT 1 FROM user_mfa WHERE user_id = ? FOR UPDATE", Integer.class, userId);
        Row r = row(userId);
        if (r.pending() == null && r.secret() != null) throw alreadyOn();
        if (r.pending() == null) throw new HandyFlowException("Start again: scan a new code first.", HttpStatus.CONFLICT, "MFA_NOT_STARTED");
        refuseWhilePaused(r, now);
        long step = Totp.step(encryption.decrypt(r.pending()), code, now);
        if (step < 0) throw wrong(userId, r, now);
        jdbc.update("UPDATE user_mfa SET secret = pending_secret, pending_secret = NULL, confirmed_at = ?, last_step = ?, failed_count = 0, locked_until = NULL WHERE user_id = ?", ts(now), step, userId);
        return newCodes(userId);
    }

    /** The old codes stop working. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<String> newCodes(UUID userId) {
        List<String> codes = MfaRules.recoveryCodes();
        jdbc.update("DELETE FROM user_mfa_recovery_codes WHERE user_id = ?", userId);
        for (String c : codes) jdbc.update("INSERT INTO user_mfa_recovery_codes (user_id, code_hash) VALUES (?, ?)", userId, UserInvitation.hashToken(MfaRules.plain(c)));
        return codes;
    }

    /** Forgets the app and the codes. Someone who needs a second factor gets the grace period again, so that they can set up a new phone. */
    @Transactional
    public boolean remove(UUID userId, Instant now) {
        jdbc.update("DELETE FROM user_mfa_recovery_codes WHERE user_id = ?", userId);
        return jdbc.update("UPDATE user_mfa SET secret = NULL, pending_secret = NULL, confirmed_at = NULL, failed_count = 0, locked_until = NULL, grace_started_at = ? WHERE user_id = ? AND secret IS NOT NULL", ts(now), userId) > 0;
    }

    private Row row(UUID userId) {
        return jdbc.query("SELECT grace_started_at, pending_secret, secret, last_step, failed_count, locked_until FROM user_mfa WHERE user_id = ?",
                (rs, i) -> new Row(instant(rs.getTimestamp(1)), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getInt(5), instant(rs.getTimestamp(6))), userId).stream().findFirst().orElse(Row.NONE);
    }

    private static Instant instant(Timestamp t) { return t == null ? null : t.toInstant(); }

    private static Timestamp ts(Instant i) { return Timestamp.from(i); }

    private static HandyFlowException startAgain() { return new HandyFlowException("This took too long, or it was used already. Please sign in again.", HttpStatus.GONE, "MFA_START_AGAIN"); }

    private static HandyFlowException alreadyOn() { return new HandyFlowException("Two-step sign-in is already on.", HttpStatus.CONFLICT, "MFA_ALREADY_ON"); }

    private static HandyFlowException paused(long minutes) {
        return new HandyFlowException("Too many wrong codes. Try again in " + minutes + (minutes == 1 ? " minute." : " minutes."), HttpStatus.TOO_MANY_REQUESTS, "MFA_PAUSED");
    }
}
