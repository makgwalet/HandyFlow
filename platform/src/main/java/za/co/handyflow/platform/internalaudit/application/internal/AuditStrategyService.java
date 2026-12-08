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

import java.time.Instant;
import java.util.*;

/** Multi-year audit strategy (V1153) and the check of annual plans against it. */
@Service
@RequiredArgsConstructor
public class AuditStrategyService {

    public record Strategy(UUID id, String name, int startYear, int endYear, String objectives, String status, String approvedBy, Instant approvedAt) {}
    public record Detail(Strategy strategy, List<StrategyRules.Area> areas, StrategyRules.Summary summary, String notice) {}

    static final String NOTICE = "The strategy says where the audit function intends to look over the years. The annual plans are checked against it here; a flag is something to look at, not a verdict. An approved strategy cannot be changed.";

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    private static Strategy map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Strategy((UUID) rs.getObject(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant());
    }
    private static final String SELECT = """
            SELECT s.id, s.name, s.start_year, s.end_year, s.objectives, s.status,
                   CASE WHEN s.approved_by IS NULL THEN NULL ELSE COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown') END, s.approved_at
              FROM audit_strategies s LEFT JOIN users u ON u.id = s.approved_by""";

    private Strategy find(UUID t, UUID id) {
        List<Strategy> r = jdbc.query(SELECT + " WHERE s.tenant_id = ? AND s.id = ?", AuditStrategyService::map, t, id);
        if (r.isEmpty()) throw new ResourceNotFoundException("AuditStrategy", id.toString());
        return r.get(0);
    }

    private void bad(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, StrategyRules.CODE); }

    @Transactional(readOnly = true)
    public List<Strategy> list(TenantId tenant) {
        return jdbc.query(SELECT + " WHERE s.tenant_id = ? ORDER BY s.start_year DESC, s.created_at DESC", AuditStrategyService::map, tenant.getValue());
    }

    @Transactional
    public Detail create(TenantId tenant, String name, int startYear, int endYear, String objectives, UUID by, int currentYear) {
        bad(StrategyRules.detailsProblem(name, startYear, endYear));
        UUID id = jdbc.queryForObject("INSERT INTO audit_strategies (tenant_id, name, start_year, end_year, objectives, created_by) VALUES (?,?,?,?,?,?) RETURNING id", UUID.class,
                tenant.getValue(), name.trim(), startYear, endYear, blank(objectives), by);
        trail.record(tenant, "AUDIT_STRATEGY_CREATED", "AUDIT_STRATEGY", id, null, Map.of("name", name.trim(), "from", startYear, "to", endYear));
        return detail(tenant, id, currentYear);
    }

    @Transactional
    public Detail update(TenantId tenant, UUID id, String name, String objectives, UUID by, int currentYear) {
        Strategy s = find(tenant.getValue(), id);
        bad(StrategyRules.editProblem(s.status()));
        bad(StrategyRules.detailsProblem(name, s.startYear(), s.endYear()));
        jdbc.update("UPDATE audit_strategies SET name = ?, objectives = ? WHERE id = ?", name.trim(), blank(objectives), id);
        trail.record(tenant, "AUDIT_STRATEGY_UPDATED", "AUDIT_STRATEGY", id, Map.of("name", s.name()), Map.of("name", name.trim()));
        return detail(tenant, id, currentYear);
    }

    @Transactional
    public Detail setCoverage(TenantId tenant, UUID id, UUID universeEntryId, int year, String rationale, int currentYear) {
        UUID t = tenant.getValue();
        Strategy s = find(t, id);
        bad(StrategyRules.coverageProblem(s.status(), year, s.startYear(), s.endYear(), rationale));
        if (jdbc.queryForList("SELECT 1 FROM audit_universe_entries WHERE tenant_id = ? AND id = ? AND active = true", Integer.class, t, universeEntryId).isEmpty())
            throw new ResourceNotFoundException("AuditUniverseEntry", universeEntryId.toString());
        jdbc.update("INSERT INTO audit_strategy_coverage (strategy_id, universe_entry_id, plan_year, tenant_id, rationale) VALUES (?,?,?,?,?) "
                + "ON CONFLICT (strategy_id, universe_entry_id, plan_year) DO UPDATE SET rationale = EXCLUDED.rationale", id, universeEntryId, year, t, blank(rationale));
        trail.record(tenant, "AUDIT_STRATEGY_COVERAGE_SET", "AUDIT_STRATEGY", id, null, Map.of("area", universeEntryId.toString(), "year", year));
        return detail(tenant, id, currentYear);
    }

    @Transactional
    public Detail removeCoverage(TenantId tenant, UUID id, UUID universeEntryId, int year, int currentYear) {
        Strategy s = find(tenant.getValue(), id);
        bad(StrategyRules.editProblem(s.status()));
        int n = jdbc.update("DELETE FROM audit_strategy_coverage WHERE strategy_id = ? AND universe_entry_id = ? AND plan_year = ?", id, universeEntryId, year);
        if (n > 0) trail.record(tenant, "AUDIT_STRATEGY_COVERAGE_REMOVED", "AUDIT_STRATEGY", id, Map.of("area", universeEntryId.toString(), "year", year), null);
        return detail(tenant, id, currentYear);
    }

    @Transactional
    public Detail approve(TenantId tenant, UUID id, UUID by, int currentYear) {
        Strategy s = find(tenant.getValue(), id);
        int n = jdbc.queryForObject("SELECT count(*) FROM audit_strategy_coverage WHERE strategy_id = ?", Integer.class, id);
        bad(StrategyRules.approveProblem(s.status(), n));
        jdbc.update("UPDATE audit_strategies SET status = 'APPROVED', approved_by = ?, approved_at = now() WHERE id = ? AND status = 'DRAFT'", by, id);
        trail.record(tenant, "AUDIT_STRATEGY_APPROVED", "AUDIT_STRATEGY", id, null, Map.of("name", s.name()));
        return detail(tenant, id, currentYear);
    }

    @Transactional(readOnly = true)
    public Detail detail(TenantId tenant, UUID id, int currentYear) {
        UUID t = tenant.getValue();
        Strategy s = find(t, id);
        Map<UUID, String> names = new LinkedHashMap<>(), risk = new HashMap<>();
        jdbc.query("SELECT id, name FROM audit_universe_entries WHERE tenant_id = ? AND active = true ORDER BY name", rs -> { names.put((UUID) rs.getObject(1), rs.getString(2)); }, t);
        jdbc.query("SELECT DISTINCT ON (universe_entry_id) universe_entry_id, final_audit_risk FROM audit_risk_assessments WHERE tenant_id = ? ORDER BY universe_entry_id, assessed_at DESC",
                rs -> { risk.put((UUID) rs.getObject(1), rs.getString(2)); }, t);
        Map<UUID, List<Integer>> strategyYears = new HashMap<>(), planYears = new HashMap<>();
        jdbc.query("SELECT universe_entry_id, plan_year FROM audit_strategy_coverage WHERE strategy_id = ?", rs -> { strategyYears.computeIfAbsent((UUID) rs.getObject(1), k -> new ArrayList<>()).add(rs.getInt(2)); }, id);
        jdbc.query("SELECT e.universe_entry_id, p.plan_year FROM audit_plan_entries e JOIN audit_annual_plans p ON p.id = e.plan_id WHERE e.tenant_id = ? AND e.status <> 'DEFERRED'",
                rs -> { planYears.computeIfAbsent((UUID) rs.getObject(1), k -> new ArrayList<>()).add(rs.getInt(2)); }, t);
        List<StrategyRules.Area> areas = new ArrayList<>();
        names.forEach((uid, name) -> areas.add(StrategyRules.analyse(uid, name, risk.get(uid), strategyYears.getOrDefault(uid, List.of()), planYears.getOrDefault(uid, List.of()), s.startYear(), s.endYear(), currentYear)));
        return new Detail(s, areas, StrategyRules.summarise(areas), NOTICE);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim().substring(0, Math.min(2000, s.trim().length())); }
}
