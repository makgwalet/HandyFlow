package za.co.handyflow.platform.workers.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.identity.WorkerMemberships;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.JwtService;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.WorkerApp;
import za.co.handyflow.platform.shared.WorkerApps;
import za.co.handyflow.platform.shared.WorkerGate;
import za.co.handyflow.platform.shared.WorkerToken;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Registering a phone and signing in on it. Three things have to be right: the phone has a key that a supervisor let in with a one-time code, the request is signed with it,
 * and the person knows the PIN. A staff number and a PIN are worth nothing on another phone, and a stolen renewal token is worth nothing without the key.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkerSignIn implements WorkerGate {

    /** @param signedAt milliseconds since 1970 by the clock of the phone, higher at each request @param signature Ed25519 in base64url, over {@link WorkerRules#signed} */
    public record Proof(UUID deviceId, long signedAt, String signature) {}

    /** @param staffNo filled in on the sign-in screen of a phone that is for one person */
    public record Registered(UUID deviceId, String app, String appName, String company, boolean shared, String staffNo, int offlineHours) {}

    /**
     * @param sendOnly      it can only send what was saved: somebody else has the shared phone now, or the person has left
     * @param mustChangePin the token gives nothing until a new PIN was chosen
     * @param offlineHours  how long the app may be used without contact, counted from now
     */
    public record Session(String accessToken, long expiresIn, String refreshToken, Instant refreshTokenExpiresAt, UUID userId, UUID tenantId, String firstName, String lastName, String staffNo,
                          Set<String> permissions, boolean mustChangePin, boolean sendOnly, int offlineHours, Instant serverTime) {}

    private record Device(UUID id, UUID tenant, String app, String key, UUID owner, boolean revoked, long lastSigned) {}
    private record Worker(UUID id, String staffNo, String pinHash, boolean mustChange, int failures, Instant lockedUntil) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final WorkerMemberships members;
    private final WorkerApps apps;
    private final ActivityDays days;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    // ── The phone ───────────────────────────────────────────────────────────────────────────────────────────────────

    public Registered register(String typedCode, String publicKey, String model) {
        if (WorkerRules.key(publicKey) == null) throw refuse(HttpStatus.BAD_REQUEST, "KEY_WRONG", "The key of this phone could not be read. Install the app again.");
        return tx.execute(s -> {
            Instant now = clock.instant();
            // One statement, so that two phones with the same code cannot both get in.
            var code = jdbc.query("UPDATE worker_activation_codes SET used_at = ? WHERE code_hash = ? AND used_at IS NULL AND expires_at > ? RETURNING id, tenant_id, app, membership_id, device_name",
                    (rs, i) -> Map.of("id", rs.getObject(1, UUID.class), "tenant", rs.getObject(2, UUID.class), "app", rs.getString(3), "owner", rs.getObject(4) == null ? "" : rs.getObject(4, UUID.class), "name", rs.getString(5)),
                    Timestamp.from(now), WorkerRules.sha256(WorkerRules.plainCode(typedCode)), Timestamp.from(now)).stream().findFirst()
                    .orElseThrow(() -> refuse(HttpStatus.UNAUTHORIZED, "CODE_WRONG", "This code is not right or has run out. Ask your supervisor for a new one."));
            UUID tenant = (UUID) code.get("tenant"), owner = code.get("owner") instanceof UUID u ? u : null, device = UUID.randomUUID();
            String app = (String) code.get("app"), name = (String) code.get("name");
            // A phone that is for one person replaces the one they had for this app.
            if (owner != null)
                for (UUID old : jdbc.queryForList("SELECT id FROM worker_devices WHERE tenant_id = ? AND membership_id = ? AND app = ? AND revoked_at IS NULL", UUID.class, tenant, owner, app))
                    revoke(tenant, old, null, "Replaced by another phone", now);
            jdbc.update("INSERT INTO worker_devices (id, tenant_id, app, name, model, public_key, membership_id, activated_at, last_seen_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    device, tenant, app, name, model == null ? null : cut(model.trim(), 100), publicKey, owner, Timestamp.from(now), Timestamp.from(now));
            jdbc.update("UPDATE worker_activation_codes SET device_id = ? WHERE id = ?", device, code.get("id"));
            members.record(TenantId.of(tenant), null, "The phone itself", "WORKER_DEVICE_REGISTERED", "WORKER_DEVICE", device, name, Map.of("app", app, "shared", owner == null));
            String staffNo = owner == null ? null : jdbc.queryForObject("SELECT staff_no FROM workers WHERE membership_id = ?", String.class, owner);
            return new Registered(device, app, apps.find(app).map(WorkerApp::name).orElse(app), jdbc.queryForObject("SELECT name FROM tenants WHERE id = ?", String.class, tenant), owner == null, staffNo, offlineHours(tenant));
        });
    }

    /** Ends every session on it. The app wipes itself when it next hears DEVICE_REVOKED. */
    boolean revoke(UUID tenant, UUID device, UUID by, String reason, Instant now) {
        if (jdbc.update("UPDATE worker_devices SET revoked_at = ?, revoked_by = ?, revoke_reason = ? WHERE id = ? AND tenant_id = ? AND revoked_at IS NULL", Timestamp.from(now), by, cut(reason, 300), device, tenant) == 0) return false;
        endSessions("device_id = ?", "Phone blocked", now, device);
        return true;
    }

    /** @param where a condition of our own code */
    void endSessions(String where, String reason, Instant now, Object... args) {
        Object[] all = new Object[args.length + 2];
        all[0] = Timestamp.from(now); all[1] = reason;
        System.arraycopy(args, 0, all, 2, args.length);
        jdbc.query("UPDATE worker_sessions SET ended_at = ?, end_reason = ? WHERE ended_at IS NULL AND " + where + " RETURNING id", (rs, i) -> { gate.remove(rs.getObject(1, UUID.class)); return 1; }, all);
    }

    // ── Signing in ──────────────────────────────────────────────────────────────────────────────────────────────────

    /** @param who staff number or phone number */
    public Session signIn(Proof proof, String who, String pin) {
        return committed(() -> {
            Instant now = clock.instant();
            Device d = proved(proof, now, "SIGN_IN", who == null ? "" : who, pin == null ? "" : pin);
            Worker w = worker(d.tenant(), who);
            if (w == null) { encoder.matches(pin == null ? "" : pin, NOBODY); return refuse(HttpStatus.UNAUTHORIZED, "PIN_WRONG", WRONG); }   // as slow as a real one
            if (w.lockedUntil() != null && w.lockedUntil().isAfter(now)) return locked(w.lockedUntil(), now);
            if (!encoder.matches(pin == null ? "" : pin, w.pinHash())) return wrongPin(d, w, now);
            jdbc.update("UPDATE workers SET pin_failures = 0, pin_locked_until = NULL WHERE membership_id = ?", w.id());

            if (d.owner() != null && !d.owner().equals(w.id())) return refuse(HttpStatus.FORBIDDEN, "DEVICE_NOT_YOURS", "This phone is registered for somebody else. Ask your supervisor to register it for you.");
            WorkerMemberships.State m = members.of(w.id());
            if (!m.open()) return refuse(HttpStatus.FORBIDDEN, "ACCESS_ENDED", "Your access has ended. Ask your supervisor.");
            if (!hasApp(w.id(), d.app()) || rights(m, d.app()).isEmpty()) return refuse(HttpStatus.FORBIDDEN, "APP_NOT_ALLOWED", "You do not have this app. Ask your supervisor.");

            // Whoever had the shared phone before keeps a session that can only send what they saved, under their own name.
            endSessions("device_id = ? AND membership_id = ?", "Signed in again", now, d.id(), w.id());
            for (UUID other : jdbc.query("UPDATE worker_sessions SET handed_over_at = ? WHERE device_id = ? AND ended_at IS NULL AND handed_over_at IS NULL RETURNING id", (rs, i) -> rs.getObject(1, UUID.class), Timestamp.from(now), d.id())) gate.remove(other);
            UUID session = UUID.randomUUID();
            String token = WorkerRules.newToken(random);
            jdbc.update("INSERT INTO worker_sessions (id, tenant_id, device_id, membership_id, app, token_hash, created_at, last_used_at, expires_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    session, d.tenant(), d.id(), w.id(), d.app(), WorkerRules.sha256(token), Timestamp.from(now), Timestamp.from(now), Timestamp.from(now.plus(WorkerRules.SESSION_LIFE)));
            days.count(d.tenant(), w.id(), d.app(), now);
            members.record(TenantId.of(d.tenant()), w.id(), name(m), "WORKER_SIGNED_IN", "WORKER_DEVICE", d.id(), w.staffNo(), Map.of("app", d.app()));
            return session(m, w, d, session, token, false, now);
        });
    }

    /** With the last renewal token or the one before it: an answer that got lost on the way must not lock a driver out, and the signature shows that it is the same phone. */
    public Session renew(Proof proof, String token) {
        return committed(() -> {
            Instant now = clock.instant();
            Device d = proved(proof, now, "RENEW", token == null ? "" : token);
            String hash = WorkerRules.sha256(token == null ? "" : token);
            record Row(UUID id, UUID member, Instant expires, boolean handedOver, boolean ended) {}
            Row r = jdbc.query("SELECT id, membership_id, expires_at, handed_over_at IS NOT NULL, ended_at IS NOT NULL FROM worker_sessions WHERE device_id = ? AND (token_hash = ? OR previous_hash = ?) FOR UPDATE",
                    (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getTimestamp(3).toInstant(), rs.getBoolean(4), rs.getBoolean(5)), d.id(), hash, hash).stream().findFirst().orElse(null);
            if (r == null || r.ended() || !r.expires().isAfter(now)) return refuse(HttpStatus.UNAUTHORIZED, "SESSION_ENDED", "Sign in again with your PIN.");

            WorkerMemberships.State m = members.of(r.member());
            boolean left = !m.open() && m.endedAt() != null && !m.endedAt().isAfter(now);
            if (!m.open() && !left) return refuse(HttpStatus.FORBIDDEN, "ACCESS_PAUSED", "Your access is paused. What you saved stays on this phone. Ask your supervisor.");
            if (left && m.endedAt().plus(WorkerRules.AFTER_END).isBefore(now)) { endSessions("id = ?", "Access ended", now, r.id()); return refuse(HttpStatus.UNAUTHORIZED, "ACCESS_ENDED", "Your access has ended."); }
            if (!left && !hasApp(r.member(), d.app())) return refuse(HttpStatus.FORBIDDEN, "APP_NOT_ALLOWED", "You do not have this app any more. Ask your supervisor.");

            String next = WorkerRules.newToken(random);
            jdbc.update("UPDATE worker_sessions SET previous_hash = ?, token_hash = ?, last_used_at = ?, expires_at = ? WHERE id = ?", hash, WorkerRules.sha256(next), Timestamp.from(now), Timestamp.from(now.plus(WorkerRules.SESSION_LIFE)), r.id());
            return session(m, workerById(r.member()), d, r.id(), next, left || r.handedOver(), now);
        });
    }

    public void signOut(WorkerToken t) { endSessions("id = ?", "Signed out", clock.instant(), t.sessionId()); }

    /** Every other session of the person ends, because somebody may have known the old PIN. */
    public void changePin(UUID person, WorkerToken t, String old, String next) {
        committed(() -> {
            Instant now = clock.instant();
            Worker w = workerById(person);
            if (w.lockedUntil() != null && w.lockedUntil().isAfter(now)) return locked(w.lockedUntil(), now);
            if (!encoder.matches(old == null ? "" : old, w.pinHash())) return wrongPin(null, w, now);
            if (WorkerRules.weakPin(next)) return refuse(HttpStatus.UNPROCESSABLE_ENTITY, "PIN_WEAK", "Choose six digits that are harder to guess: no run such as 123456 and no repeats.");
            if (next.equals(old)) return refuse(HttpStatus.UNPROCESSABLE_ENTITY, "PIN_SAME", "Choose another PIN than the one you have.");
            jdbc.update("UPDATE workers SET pin_hash = ?, pin_must_change = FALSE, pin_set_at = ?, pin_failures = 0, pin_locked_until = NULL WHERE membership_id = ?", encoder.encode(next), Timestamp.from(now), person);
            endSessions("membership_id = ? AND id <> ?", "PIN changed", now, person, t.sessionId());
            return null;
        });
    }

    // ── WorkerGate ──────────────────────────────────────────────────────────────────────────────────────────────────

    private record Open(boolean live, boolean handedOver, long readAt) {}

    /** At most 15 seconds old, cleared here when a session changes on this server and by time on the others. So a lost phone is shut out within 15 seconds everywhere. */
    private static final long GATE_MS = 15_000;
    private final Map<UUID, Open> gate = new ConcurrentHashMap<>();

    @Override
    public boolean open(WorkerToken t) {
        long now = clock.millis();
        Open o = gate.get(t.sessionId());
        if (o == null || now - o.readAt() >= GATE_MS) {
            o = jdbc.query("SELECT s.ended_at IS NULL AND d.revoked_at IS NULL, s.handed_over_at IS NOT NULL FROM worker_sessions s JOIN worker_devices d ON d.id = s.device_id WHERE s.id = ? AND s.device_id = ?",
                    (rs, i) -> new Open(rs.getBoolean(1), rs.getBoolean(2), now), t.sessionId(), t.deviceId()).stream().findFirst().orElse(new Open(false, false, now));
            if (gate.size() > 20_000) gate.values().removeIf(x -> now - x.readAt() >= GATE_MS);
            gate.put(t.sessionId(), o);
        }
        return o.live() && (t.sendOnly() || !o.handedOver());
    }

    // ── Parts ───────────────────────────────────────────────────────────────────────────────────────────────────────

    private static final String WRONG = "The staff number or PIN is not right.";
    /** A hash that nothing matches, at the usual cost. */
    private static final String NOBODY = "$2a$12$C6UzMDM.H6dfI/f/IKcEeO7ZBBcB/xQ2ZpX8KqYgqD1b6JvQvG8xS";

    private Device proved(Proof p, Instant now, String purpose, String... parts) {
        Device d = p == null || p.deviceId() == null ? null : jdbc.query("SELECT id, tenant_id, app, public_key, membership_id, revoked_at IS NOT NULL, last_signed_ms FROM worker_devices WHERE id = ? FOR UPDATE",
                (rs, i) -> new Device(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getBoolean(6), rs.getLong(7)), p.deviceId()).stream().findFirst().orElse(null);
        if (d == null || !WorkerRules.signedBy(d.key(), WorkerRules.signed(purpose, p.deviceId().toString(), p.signedAt(), parts), p.signature()))
            throw refuse(HttpStatus.UNAUTHORIZED, "DEVICE_UNKNOWN", "This phone is not registered. Ask your supervisor for a code.");
        // Only to the phone itself, because the app wipes everything when it hears this.
        if (d.revoked()) throw refuse(HttpStatus.UNAUTHORIZED, "DEVICE_REVOKED", "This phone was blocked. Ask your supervisor.");
        if (Math.abs(now.toEpochMilli() - p.signedAt()) > WorkerRules.CLOCK_SKEW.toMillis()) throw refuse(HttpStatus.BAD_REQUEST, "DEVICE_CLOCK", "The clock of this phone is wrong.");   // the app takes the time from the Date header
        if (p.signedAt() <= d.lastSigned()) throw refuse(HttpStatus.CONFLICT, "DEVICE_REPEATED", "This request was used already. Try again.");
        jdbc.update("UPDATE worker_devices SET last_signed_ms = ?, last_seen_at = ? WHERE id = ?", p.signedAt(), Timestamp.from(now), d.id());
        return d;
    }

    private HandyFlowException wrongPin(Device d, Worker w, Instant now) {
        boolean lock = w.failures() + 1 >= WorkerRules.PIN_TRIES;
        jdbc.update("UPDATE workers SET pin_failures = ?, pin_locked_until = ? WHERE membership_id = ?", lock ? 0 : w.failures() + 1, lock ? Timestamp.from(now.plus(WorkerRules.PIN_LOCK)) : null, w.id());
        if (!lock) return refuse(HttpStatus.UNAUTHORIZED, "PIN_WRONG", WRONG);
        UUID tenant = jdbc.queryForObject("SELECT tenant_id FROM workers WHERE membership_id = ?", UUID.class, w.id());
        members.record(TenantId.of(tenant), null, null, "WORKER_PIN_LOCKED", "USER", w.id(), w.staffNo(), d == null ? Map.of() : Map.of("device", d.id().toString()));
        return locked(now.plus(WorkerRules.PIN_LOCK), now);
    }

    private static HandyFlowException locked(Instant until, Instant now) {
        return refuse(HttpStatus.TOO_MANY_REQUESTS, "PIN_LOCKED", "Too many wrong PINs. Try again in " + Math.max(1, java.time.Duration.between(now, until).toMinutes()) + " minutes, or ask your supervisor for a new PIN.");
    }

    private Session session(WorkerMemberships.State m, Worker w, Device d, UUID session, String token, boolean sendOnly, Instant now) {
        Set<String> rights = sendOnly || w.mustChange() ? Set.of() : rights(m, d.app());
        String access = jwt.generateWorkerToken(w.id(), d.tenant(), m.firstName(), m.lastName(), rights, m.version(), m.readAt(), new WorkerToken(d.app(), d.id(), session, sendOnly));
        return new Session(access, JwtService.WORKER_TOKEN.toSeconds(), token, now.plus(WorkerRules.SESSION_LIFE), w.id(), d.tenant(), m.firstName(), m.lastName(), w.staffNo(), rights, !sendOnly && w.mustChange(), sendOnly, offlineHours(d.tenant()), now);
    }

    /** What the person has and the app may carry. */
    Set<String> rights(WorkerMemberships.State m, String app) {
        Set<String> out = new TreeSet<>(m.permissions());
        out.retainAll(apps.find(app).map(WorkerApp::permissions).orElse(Set.of()));
        return out;
    }

    boolean hasApp(UUID member, String app) { return !jdbc.queryForList("SELECT 1 FROM worker_apps WHERE membership_id = ? AND app = ?", Integer.class, member, app).isEmpty(); }

    int offlineHours(UUID tenant) { return jdbc.queryForList("SELECT offline_hours FROM worker_settings WHERE tenant_id = ?", Integer.class, tenant).stream().findFirst().orElse(WorkerRules.MOST_OFFLINE_HOURS); }

    private static final String WORKER = "SELECT membership_id, staff_no, pin_hash, pin_must_change, pin_failures, pin_locked_until FROM workers WHERE ";

    private Worker worker(UUID tenant, String who) {
        String w = who == null ? "" : who.trim();
        var byNumber = jdbc.query(WORKER + "tenant_id = ? AND left_at IS NULL AND upper(staff_no) = upper(?) FOR UPDATE", (rs, i) -> read(rs), tenant, w);
        if (!byNumber.isEmpty()) return byNumber.get(0);
        String phone = WorkerRules.phone(w);
        if (phone == null) return null;
        var byPhone = jdbc.query(WORKER + "tenant_id = ? AND left_at IS NULL AND phone = ? FOR UPDATE", (rs, i) -> read(rs), tenant, phone);
        return byPhone.size() == 1 ? byPhone.get(0) : null;   // two people with one number use the staff number
    }

    private Worker workerById(UUID member) { return jdbc.query(WORKER + "membership_id = ? FOR UPDATE", (rs, i) -> read(rs), member).stream().findFirst().orElseThrow(() -> refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Worker not found")); }

    private static Worker read(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp l = rs.getTimestamp(6);
        return new Worker(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getInt(5), l == null ? null : l.toInstant());
    }

    /** A refusal is returned instead of thrown, because throwing it would take back the count of wrong PINs. */
    private Session committed(Supplier<Object> work) {
        Object out = tx.execute(s -> work.get());
        if (out instanceof HandyFlowException e) throw e;
        return (Session) out;
    }

    private static String name(WorkerMemberships.State m) { return (m.firstName() + " " + m.lastName()).trim(); }
    private static String cut(String s, int most) { return s.length() > most ? s.substring(0, most) : s; }
    static HandyFlowException refuse(HttpStatus status, String code, String message) { return new HandyFlowException(message, status, code); }
}
