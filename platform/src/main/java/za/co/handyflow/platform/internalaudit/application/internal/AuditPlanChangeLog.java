package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Append-only history of changes to annual audit plans (V1099). */
@Component
@RequiredArgsConstructor
public class AuditPlanChangeLog {
    public record Change(long id, int revision, String changeType, UUID entryId, String universeEntryName, String summary,
                         String reason, String planStatus, UUID changedBy, Instant changedAt) {}

    private final JdbcTemplate jdbc;

    /** Adds the next revision for the plan (the plan row is locked first so two changes cannot take the same number). */
    public void record(UUID tenant, UUID planId, String changeType, UUID entryId, String universeEntryName, String summary,
                       String reason, String planStatus, UUID changedBy) {
        jdbc.query("SELECT id FROM audit_annual_plans WHERE id = ? FOR UPDATE", rs -> { }, planId);
        jdbc.update("""
                INSERT INTO audit_plan_changes (tenant_id, plan_id, revision, change_type, entry_id, universe_entry_name, summary, reason, plan_status, changed_by)
                SELECT ?, ?, COALESCE(MAX(revision), 0) + 1, ?, ?, ?, ?, ?, ?, ? FROM audit_plan_changes WHERE plan_id = ?
                """, tenant, planId, changeType, entryId, universeEntryName, summary,
                reason == null || reason.isBlank() ? null : reason.trim(), planStatus, changedBy, planId);
    }

    public List<Change> forPlan(UUID tenant, UUID planId) {
        return jdbc.query("""
                SELECT id, revision, change_type, entry_id, universe_entry_name, summary, reason, plan_status, changed_by, changed_at
                FROM audit_plan_changes WHERE tenant_id = ? AND plan_id = ? ORDER BY revision DESC
                """, (rs, i) -> new Change(rs.getLong(1), rs.getInt(2), rs.getString(3), (UUID) rs.getObject(4), rs.getString(5), rs.getString(6),
                rs.getString(7), rs.getString(8), (UUID) rs.getObject(9), rs.getTimestamp(10).toInstant()), tenant, planId);
    }
}
