package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Who took or checked a workpaper file, and what fingerprint it had at the time (V1095). Append-only. */
@Component
@RequiredArgsConstructor
public class AuditWorkpaperAccessLog {
    public record Entry(long id, UUID userId, String action, String sha256Seen, Instant at) {}

    private final JdbcTemplate jdbc;

    public void record(UUID tenant, UUID fileId, UUID userId, String action, String sha256Seen) {
        jdbc.update("INSERT INTO audit_workpaper_access_log (tenant_id, file_id, user_id, action, sha256_seen) VALUES (?, ?, ?, ?, ?)",
                tenant, fileId, userId, action, sha256Seen);
    }

    public List<Entry> forFile(UUID tenant, UUID fileId, int limit) {
        return jdbc.query("""
                SELECT id, user_id, action, sha256_seen, at FROM audit_workpaper_access_log
                WHERE tenant_id = ? AND file_id = ? ORDER BY at DESC, id DESC LIMIT ?
                """, (rs, i) -> new Entry(rs.getLong(1), (UUID) rs.getObject(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()),
                tenant, fileId, limit);
    }
}
