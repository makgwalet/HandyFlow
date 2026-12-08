package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.*;

/** Combined assurance map (V1154). */
@Service
@RequiredArgsConstructor
public class AuditAssuranceService {

    public record Map_(List<AssuranceRules.Area> areas, AssuranceRules.Summary summary, String notice) {}

    static final String NOTICE = "This map lists who says they give assurance over each area. It does not judge how good that assurance is, and a flag is something to look at, not a verdict. Relying on another provider is for a person to decide.";

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    @Transactional(readOnly = true)
    public Map_ map(TenantId tenant, LocalDate today) {
        UUID t = tenant.getValue();
        java.util.Map<UUID, String> names = new LinkedHashMap<>(), risk = new HashMap<>();
        jdbc.query("SELECT id, name FROM audit_universe_entries WHERE tenant_id = ? AND active = true ORDER BY name", rs -> { names.put((UUID) rs.getObject(1), rs.getString(2)); }, t);
        jdbc.query("SELECT DISTINCT ON (universe_entry_id) universe_entry_id, final_audit_risk FROM audit_risk_assessments WHERE tenant_id = ? ORDER BY universe_entry_id, assessed_at DESC", rs -> { risk.put((UUID) rs.getObject(1), rs.getString(2)); }, t);
        java.util.Map<UUID, List<AssuranceRules.Provider>> by = new HashMap<>();
        jdbc.query("SELECT id, universe_entry_id, line, provider, activity, last_done, every_months, note FROM audit_assurance_providers WHERE tenant_id = ? ORDER BY created_at", rs -> {
            by.computeIfAbsent((UUID) rs.getObject(2), k -> new ArrayList<>()).add(AssuranceRules.provider((UUID) rs.getObject(1), rs.getString(3), rs.getString(4), rs.getString(5),
                    rs.getDate(6) == null ? null : rs.getDate(6).toLocalDate(), (Integer) rs.getObject(7), rs.getString(8), today));
        }, t);
        List<AssuranceRules.Area> areas = new ArrayList<>();
        names.forEach((id, name) -> areas.add(AssuranceRules.analyse(id, name, risk.get(id), by.getOrDefault(id, List.of()))));
        return new Map_(areas, AssuranceRules.summarise(areas), NOTICE);
    }

    private void bad(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, AssuranceRules.CODE); }

    private void requireArea(UUID t, UUID universeEntryId) {
        if (jdbc.queryForList("SELECT 1 FROM audit_universe_entries WHERE tenant_id = ? AND id = ? AND active = true", Integer.class, t, universeEntryId).isEmpty())
            throw new ResourceNotFoundException("AuditUniverseEntry", universeEntryId.toString());
    }

    private static String text(String s) { return s == null || s.isBlank() ? null : s.trim().substring(0, Math.min(300, s.trim().length())); }

    @Transactional
    public Map_ add(TenantId tenant, UUID universeEntryId, String line, String provider, String activity, LocalDate lastDone, Integer every, String note, UUID by, LocalDate today) {
        UUID t = tenant.getValue();
        requireArea(t, universeEntryId);
        int n = jdbc.queryForObject("SELECT count(*) FROM audit_assurance_providers WHERE tenant_id = ? AND universe_entry_id = ?", Integer.class, t, universeEntryId);
        bad(AssuranceRules.problem(line, provider, activity, lastDone, every, today, n));
        UUID id = jdbc.queryForObject("INSERT INTO audit_assurance_providers (tenant_id, universe_entry_id, line, provider, activity, last_done, every_months, note, created_by) VALUES (?,?,?,?,?,?,?,?,?) RETURNING id",
                UUID.class, t, universeEntryId, line, provider.trim(), activity.trim(), lastDone, every, text(note), by);
        trail.record(tenant, "AUDIT_ASSURANCE_ADDED", "AUDIT_UNIVERSE_ENTRY", universeEntryId, null, java.util.Map.of("providerId", id.toString(), "line", line, "provider", provider.trim()));
        return map(tenant, today);
    }

    @Transactional
    public Map_ update(TenantId tenant, UUID id, String line, String provider, String activity, LocalDate lastDone, Integer every, String note, LocalDate today) {
        UUID t = tenant.getValue();
        List<UUID> area = jdbc.queryForList("SELECT universe_entry_id FROM audit_assurance_providers WHERE tenant_id = ? AND id = ?", UUID.class, t, id);
        if (area.isEmpty()) throw new ResourceNotFoundException("AuditAssuranceProvider", id.toString());
        bad(AssuranceRules.problem(line, provider, activity, lastDone, every, today, 0));
        jdbc.update("UPDATE audit_assurance_providers SET line = ?, provider = ?, activity = ?, last_done = ?, every_months = ?, note = ? WHERE id = ?", line, provider.trim(), activity.trim(), lastDone, every, text(note), id);
        trail.record(tenant, "AUDIT_ASSURANCE_CHANGED", "AUDIT_UNIVERSE_ENTRY", area.get(0), null, java.util.Map.of("providerId", id.toString(), "line", line));
        return map(tenant, today);
    }

    @Transactional
    public Map_ remove(TenantId tenant, UUID id, LocalDate today) {
        UUID t = tenant.getValue();
        List<UUID> area = jdbc.queryForList("SELECT universe_entry_id FROM audit_assurance_providers WHERE tenant_id = ? AND id = ?", UUID.class, t, id);
        if (area.isEmpty()) throw new ResourceNotFoundException("AuditAssuranceProvider", id.toString());
        jdbc.update("DELETE FROM audit_assurance_providers WHERE id = ?", id);
        trail.record(tenant, "AUDIT_ASSURANCE_REMOVED", "AUDIT_UNIVERSE_ENTRY", area.get(0), java.util.Map.of("providerId", id.toString()), null);
        return map(tenant, today);
    }
}
