package za.co.handyflow.platform.internalaudit.application.internal;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Append-only snapshots of annual plans (V1131): version 1 when the plan is approved, the next number after each approved change. */
@Component
@RequiredArgsConstructor
public class AuditPlanVersions {
    public record Version(UUID id, int version, String source, String reason, UUID requestId, UUID createdBy, Instant createdAt,
                          List<Map<String, Object>> entries, List<String> changesFromPrevious) {}

    private static final ObjectMapper JSON = new ObjectMapper();
    private final JdbcTemplate jdbc;

    /** Snapshots the plan's entries as they are right now. The plan row is locked first so two writers cannot take the same number. */
    public int snapshot(UUID tenant, UUID planId, String source, String reason, UUID requestId, UUID by) {
        jdbc.query("SELECT id FROM audit_annual_plans WHERE id = ? FOR UPDATE", rs -> { }, planId);
        Integer v = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM audit_plan_versions WHERE plan_id = ?", Integer.class, planId);
        jdbc.update("""
                INSERT INTO audit_plan_versions (tenant_id, plan_id, version, source, reason, request_id, entries, created_by)
                SELECT ?, ?, ?, ?, ?, ?, COALESCE(jsonb_agg(jsonb_build_object(
                         'entryId', e.id, 'universeEntryId', e.universe_entry_id, 'area', u.name, 'quarter', e.planned_quarter,
                         'status', e.status, 'rationale', e.rationale) ORDER BY u.name, e.id), '[]'::jsonb), ?
                FROM audit_plan_entries e JOIN audit_universe_entries u ON u.id = e.universe_entry_id
                WHERE e.tenant_id = ? AND e.plan_id = ?
                """, tenant, planId, v, source, reason == null || reason.isBlank() ? null : reason.trim(), requestId, by, tenant, planId);
        return v;
    }

    /** Newest first; each version lists what differs from the one before it (version 1 lists nothing). */
    public List<Version> forPlan(UUID tenant, UUID planId) {
        List<Version> asc = new ArrayList<>(jdbc.query("""
                SELECT id, version, source, reason, request_id, created_by, created_at, entries::text
                FROM audit_plan_versions WHERE tenant_id = ? AND plan_id = ? ORDER BY version
                """, (rs, i) -> new Version((UUID) rs.getObject(1), rs.getInt(2), rs.getString(3), rs.getString(4), (UUID) rs.getObject(5),
                (UUID) rs.getObject(6), rs.getTimestamp(7).toInstant(), parse(rs.getString(8)), List.of()), tenant, planId));
        List<Version> out = new ArrayList<>();
        for (int i = 0; i < asc.size(); i++) {
            Version v = asc.get(i);
            List<String> diff = i == 0 ? List.of() : PlanVersionRules.compare(asc.get(i - 1).entries(), v.entries());
            out.add(new Version(v.id(), v.version(), v.source(), v.reason(), v.requestId(), v.createdBy(), v.createdAt(), v.entries(), diff));
        }
        java.util.Collections.reverse(out);
        return out;
    }

    private static List<Map<String, Object>> parse(String json) {
        try { return JSON.readValue(json, new TypeReference<List<Map<String, Object>>>() { }); }
        catch (Exception e) { throw new IllegalStateException("A stored plan version could not be read", e); }
    }
}
