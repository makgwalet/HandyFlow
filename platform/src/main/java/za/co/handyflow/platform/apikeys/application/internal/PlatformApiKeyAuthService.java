package za.co.handyflow.platform.apikeys.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRequestRules;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRequestRules.KeyRow;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Array;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The database side of authenticating a request with an API key (patch 1007): find a key by its public id, note that it was used, and keep the
 * access history. No secret is ever read back, logged or written here; only the stored hash is read.
 */
@Service
@RequiredArgsConstructor
public class PlatformApiKeyAuthService {

    private final JdbcTemplate jdbc;

    public record AccessView(String method, String path, String outcome, OffsetDateTime at, String remoteIp) {}

    /** The key with this public id, or null. The id is globally unique; the row says which company it belongs to. */
    public KeyRow find(String keyId) {
        List<KeyRow> r = jdbc.query("SELECT id, tenant_id, integration, environment, secret_hash, status, expires_at, permissions FROM platform_api_keys WHERE key_id = ?",
                (rs, i) -> {
                    Array a = rs.getArray("permissions");
                    java.sql.Timestamp exp = rs.getTimestamp("expires_at");
                    return new KeyRow(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getString("integration"), rs.getString("environment"),
                            rs.getString("secret_hash"), rs.getString("status"), exp == null ? null : exp.toInstant(),
                            a == null ? List.of() : List.of((String[]) a.getArray()));
                }, keyId);
        return r.isEmpty() ? null : r.get(0);
    }

    /** Notes the use, at most once a minute per key so a busy integration does not write on every call. */
    public void used(UUID tenantId, UUID keyId) {
        jdbc.update("UPDATE platform_api_keys SET last_used_at = NOW() WHERE tenant_id = ? AND id = ? AND (last_used_at IS NULL OR last_used_at < NOW() - INTERVAL '1 minute')",
                tenantId, keyId);
    }

    /** One line of access history. The path has no query string; nothing secret is passed in. */
    public void record(UUID tenantId, UUID keyId, String method, String path, PlatformApiKeyRequestRules.Outcome outcome, String remoteIp) {
        jdbc.update("INSERT INTO platform_api_key_access (tenant_id, key_id, method, path, outcome, remote_ip) VALUES (?, ?, ?, ?, ?, ?)",
                tenantId, keyId, method == null ? "?" : method.length() > 8 ? method.substring(0, 8) : method, PlatformApiKeyRequestRules.loggedPath(path), outcome.name(),
                remoteIp == null ? null : remoteIp.length() > 45 ? remoteIp.substring(0, 45) : remoteIp);
    }

    /** The most recent access lines for one key of one company, newest first. */
    public List<AccessView> recent(TenantId tenantId, UUID keyId, int limit) {
        int n = Math.max(1, Math.min(limit, 500));
        return jdbc.query("SELECT method, path, outcome, at, remote_ip FROM platform_api_key_access WHERE tenant_id = ? AND key_id = ? ORDER BY at DESC, id DESC LIMIT " + n,
                (rs, i) -> new AccessView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, OffsetDateTime.class), rs.getString(5)), tenantId.getValue(), keyId);
    }
}
