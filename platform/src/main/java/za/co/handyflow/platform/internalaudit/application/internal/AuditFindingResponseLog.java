package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Append-only history of management responses to findings (V1100). */
@Component
@RequiredArgsConstructor
public class AuditFindingResponseLog {
    public record Entry(long id, int revision, String position, String positionLabel, String response, UUID responderId, UUID recordedBy, Instant recordedAt) {}

    private final JdbcTemplate jdbc;

    /** Adds the next revision (the finding row is locked first so two responses cannot take the same number). */
    public void record(UUID tenant, UUID findingId, String position, String response, UUID responderId, UUID recordedBy) {
        jdbc.query("SELECT id FROM audit_findings WHERE id = ? FOR UPDATE", rs -> { }, findingId);
        jdbc.update("""
                INSERT INTO audit_finding_responses (tenant_id, finding_id, revision, position, response, responder_id, recorded_by)
                SELECT ?, ?, COALESCE(MAX(revision), 0) + 1, ?, ?, ?, ? FROM audit_finding_responses WHERE finding_id = ?
                """, tenant, findingId, position, response.trim(), responderId, recordedBy, findingId);
    }

    public List<Entry> forFinding(UUID tenant, UUID findingId) {
        return jdbc.query("""
                SELECT id, revision, position, response, responder_id, recorded_by, recorded_at FROM audit_finding_responses
                WHERE tenant_id = ? AND finding_id = ? ORDER BY revision DESC
                """, (rs, i) -> new Entry(rs.getLong(1), rs.getInt(2), rs.getString(3), ManagementResponseRules.label(rs.getString(3)), rs.getString(4),
                (UUID) rs.getObject(5), (UUID) rs.getObject(6), rs.getTimestamp(7).toInstant()), tenant, findingId);
    }
}
