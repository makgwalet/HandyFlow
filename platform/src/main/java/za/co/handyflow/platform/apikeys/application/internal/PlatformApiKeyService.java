package za.co.handyflow.platform.apikeys.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.security.SecureRandom;
import java.sql.Array;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Platform API keys, part 1: create, approve, rotate, revoke and read the history (owner decision 0800). Nothing here authenticates a request yet.
 * The secret is made once, handed back once and never stored or logged: only its SHA-256 is kept. Every query is for one company.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformApiKeyService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789";

    private final JdbcTemplate jdbc;

    public record Request(String name, String integration, String environment, List<String> permissions, Instant expiresAt) {}
    public record KeyView(UUID id, String name, String integration, String environment, String keyId, List<String> permissions, boolean highRisk,
                          String status, Instant expiresAt, UUID createdBy, Instant createdAt, UUID approvedBy, Instant approvedAt,
                          Instant revokedAt, String revokeReason, Instant lastUsedAt, UUID rotatedFrom) {}
    /** A permission the caller could give a key: one they hold themselves, never a key-management right. */
    public record Grantable(String name, String description, boolean highRisk) {}

    public record EventView(String event, UUID actorId, String detail, OffsetDateTime at) {}

    /** The new key and its secret, shown once. The secret is left out of toString so it can never reach a log by accident. */
    public record Created(KeyView key, String secret) {
        @Override public String toString() { return "Created[key=" + key + ", secret=<hidden>]"; }
    }

    @Transactional
    public Created create(TenantId tenantId, UUID actor, Collection<String> held, Request r) {
        return make(tenantId, actor, held, r, null);
    }

    private Created make(TenantId tenantId, UUID actor, Collection<String> held, Request r, UUID rotatedFrom) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this cannot be recorded.");
        String env;
        try { env = PlatformApiKeyRules.environment(r.environment()); }
        catch (IllegalArgumentException e) { throw bad(e.getMessage(), "INVALID_API_KEY"); }
        check(PlatformApiKeyRules.nameProblem(r.name()));
        check(PlatformApiKeyRules.integrationProblem(r.integration()));
        check(PlatformApiKeyRules.permissionsProblem(r.permissions()));
        check(PlatformApiKeyRules.notHeldProblem(r.permissions(), held));
        boolean high = false;
        List<String> found = new ArrayList<>();
        for (Object[] row : known(r.permissions())) {
            found.add((String) row[0]);
            if (PlatformApiKeyRules.isHighRisk((String) row[0], (String) row[1])) high = true;
        }
        for (String p : r.permissions()) if (!found.contains(p)) throw bad("'" + p + "' is not a permission this platform knows.", "INVALID_API_KEY");
        check(PlatformApiKeyRules.expiryProblem(r.expiresAt(), high, Instant.now()));

        String keyId = newKeyId();
        String secret = newSecret();
        boolean live = "LIVE".equals(env);
        String full = PlatformApiKeyRules.format(live, keyId, secret);
        String status = PlatformApiKeyRules.initialStatus(high);
        UUID id = UUID.randomUUID();
        final boolean highRisk = high;   // the lambda below needs a value that is never changed
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    INSERT INTO platform_api_keys (id, tenant_id, name, integration, environment, key_id, secret_hash, permissions, high_risk, status, expires_at, created_by, rotated_from)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""");
            ps.setObject(1, id); ps.setObject(2, tenantId.getValue()); ps.setString(3, r.name().trim()); ps.setString(4, r.integration().trim());
            ps.setString(5, env); ps.setString(6, keyId); ps.setString(7, PlatformApiKeyRules.hash(full));
            ps.setArray(8, con.createArrayOf("text", r.permissions().toArray()));
            ps.setBoolean(9, highRisk); ps.setString(10, status);
            ps.setObject(11, r.expiresAt() == null ? null : java.sql.Timestamp.from(r.expiresAt()));
            ps.setObject(12, actor); ps.setObject(13, rotatedFrom);
            return ps;
        });
        event(tenantId, id, rotatedFrom == null ? "CREATED" : "ROTATED", actor,
                "{\"integration\":\"" + r.integration().trim() + "\",\"environment\":\"" + env + "\",\"highRisk\":" + high + ",\"permissions\":" + r.permissions().size()
                        + (rotatedFrom == null ? "" : ",\"replaces\":\"" + rotatedFrom + "\"") + "}");
        log.info("[ApiKeys] key created tenant={} id={} highRisk={}", tenantId.getValue(), id, high);
        return new Created(get(tenantId, id), full);
    }

    @Transactional(readOnly = true)
    public List<KeyView> list(TenantId tenantId) {
        return jdbc.query(SELECT + " WHERE tenant_id = ? ORDER BY created_at DESC LIMIT 500", this::view, tenantId.getValue());
    }

    @Transactional(readOnly = true)
    public KeyView get(TenantId tenantId, UUID id) {
        List<KeyView> r = jdbc.query(SELECT + " WHERE tenant_id = ? AND id = ?", this::view, tenantId.getValue(), id);
        if (r.isEmpty()) throw new HandyFlowException("That API key was not found.", HttpStatus.NOT_FOUND, "API_KEY_NOT_FOUND");
        return r.get(0);
    }

    @Transactional(readOnly = true)
    public List<EventView> history(TenantId tenantId, UUID id) {
        get(tenantId, id);
        return jdbc.query("SELECT event, actor_id, detail, at FROM platform_api_key_events WHERE tenant_id = ? AND key_id = ? ORDER BY at, id",
                (rs, i) -> new EventView(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, OffsetDateTime.class)), tenantId.getValue(), id);
    }

    @Transactional
    public KeyView approve(TenantId tenantId, UUID id, UUID approver) {
        KeyView k = get(tenantId, id);
        if (!PlatformApiKeyRules.PENDING_APPROVAL.equals(k.status())) throw new HandyFlowException("This key is not waiting for approval.", HttpStatus.CONFLICT, "API_KEY_STATE");
        check(PlatformApiKeyRules.approvalProblem(k.createdBy(), approver));
        int n = jdbc.update("UPDATE platform_api_keys SET status = 'ACTIVE', approved_by = ?, approved_at = NOW() WHERE tenant_id = ? AND id = ? AND status = 'PENDING_APPROVAL'",
                approver, tenantId.getValue(), id);
        if (n == 0) throw new HandyFlowException("This key is not waiting for approval.", HttpStatus.CONFLICT, "API_KEY_STATE");
        event(tenantId, id, "APPROVED", approver, null);
        return get(tenantId, id);
    }

    /** A new key with the same name, integration, environment, permissions and expiry; the old one keeps working until it is revoked. A high-risk replacement is approved afresh. */
    @Transactional
    public Created rotate(TenantId tenantId, UUID id, UUID actor, Collection<String> held, boolean revokeOld, String reason) {
        KeyView old = get(tenantId, id);
        if (PlatformApiKeyRules.REVOKED.equals(old.status())) throw new HandyFlowException("A revoked key cannot be rotated.", HttpStatus.CONFLICT, "API_KEY_STATE");
        if (revokeOld) check(PlatformApiKeyRules.reasonProblem(reason));
        Created c = make(tenantId, actor, held, new Request(old.name(), old.integration(), old.environment(), old.permissions(), old.expiresAt()), id);
        if (revokeOld) revoke(tenantId, id, actor, reason);
        return c;
    }

    @Transactional
    public KeyView revoke(TenantId tenantId, UUID id, UUID actor, String reason) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this cannot be recorded.");
        check(PlatformApiKeyRules.reasonProblem(reason));
        KeyView k = get(tenantId, id);
        if (PlatformApiKeyRules.REVOKED.equals(k.status())) return k;
        jdbc.update("UPDATE platform_api_keys SET status = 'REVOKED', revoked_at = NOW(), revoked_by = ?, revoke_reason = ? WHERE tenant_id = ? AND id = ? AND status <> 'REVOKED'",
                actor, reason.trim(), tenantId.getValue(), id);
        event(tenantId, id, "REVOKED", actor, null);
        return get(tenantId, id);
    }

    // ── internals ──

    private static final String SELECT = """
            SELECT id, name, integration, environment, key_id, permissions, high_risk, status, expires_at, created_by, created_at, approved_by, approved_at,
                   revoked_at, revoke_reason, last_used_at, rotated_from FROM platform_api_keys""";

    private KeyView view(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        Array a = rs.getArray("permissions");
        List<String> perms = a == null ? List.of() : List.of((String[]) a.getArray());
        Instant now = Instant.now();
        Instant exp = ts(rs, "expires_at");
        return new KeyView(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("integration"), rs.getString("environment"), rs.getString("key_id"), perms,
                rs.getBoolean("high_risk"), PlatformApiKeyRules.effectiveStatus(rs.getString("status"), exp, now), exp, rs.getObject("created_by", UUID.class), ts(rs, "created_at"),
                rs.getObject("approved_by", UUID.class), ts(rs, "approved_at"), ts(rs, "revoked_at"), rs.getString("revoke_reason"), ts(rs, "last_used_at"), rs.getObject("rotated_from", UUID.class));
    }

    private static Instant ts(java.sql.ResultSet rs, String c) throws java.sql.SQLException {
        java.sql.Timestamp t = rs.getTimestamp(c);
        return t == null ? null : t.toInstant();
    }

    /** The permissions the caller holds that a key could be given, by name, with whether each makes the key sensitive (it must then expire and wait for a second person). */
    @Transactional(readOnly = true)
    public List<Grantable> grantable(Collection<String> held) {
        List<String> names = held == null ? List.of() : held.stream().filter(n -> n != null && PlatformApiKeyRules.permissionsProblem(List.of(n)) == null).distinct().toList();
        if (names.isEmpty()) return List.of();
        return jdbc.query("SELECT name, description, sensitivity FROM permissions WHERE name = ANY (?) ORDER BY name",
                (rs, i) -> new Grantable(rs.getString(1), rs.getString(2), PlatformApiKeyRules.isHighRisk(rs.getString(1), rs.getString(3))), (Object) names.toArray(new String[0]));
    }

    private List<Object[]> known(Collection<String> names) {
        return jdbc.query("SELECT name, sensitivity FROM permissions WHERE name = ANY (?)",
                (rs, i) -> new Object[]{rs.getString(1), rs.getString(2)}, (Object) names.toArray(new String[0]));
    }

    private void event(TenantId tenantId, UUID keyId, String event, UUID actor, String detail) {
        jdbc.update("INSERT INTO platform_api_key_events (tenant_id, key_id, event, actor_id, detail) VALUES (?, ?, ?, ?, ?)", tenantId.getValue(), keyId, event, actor, detail);
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, ?, ?::jsonb)",
                tenantId.getValue(), actor, "API_KEY_" + event, "API_KEY", keyId, detail == null ? "{}" : detail);
    }

    private static String newKeyId() {
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) sb.append(ID_CHARS.charAt(RANDOM.nextInt(ID_CHARS.length())));
        return sb.toString();
    }

    private static String newSecret() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static void check(String problem) { if (problem != null) throw bad(problem, "INVALID_API_KEY"); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
}
