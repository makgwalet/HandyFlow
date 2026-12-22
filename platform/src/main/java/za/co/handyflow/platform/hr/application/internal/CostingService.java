package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.CostingRules;
import za.co.handyflow.platform.hr.dto.CostingDtos;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Cost centres and pay groups. Nobody has either until payroll configurers set them. A pay run limited to a group covers only its members; each run
 * keeps every person's cost centre as it was when the run was calculated, so a later move never changes a finished run.
 */
@Service
@RequiredArgsConstructor
public class CostingService {

    static final String NOTE = "A person with no cost centre or pay group is treated as before. A pay run limited to a group pays only that group's members; "
            + "a run for everyone cannot overlap any other run for the same days, and a run for one group cannot overlap a run for the same group or for everyone. "
            + "A move takes effect in runs calculated from now on; runs already calculated keep their cost centres.";

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public CostingDtos.View view(TenantId t) {
        List<CostingDtos.CostCentre> centres = jdbc.query("SELECT id, code, name, active FROM hr_cost_centres WHERE tenant_id = ? ORDER BY code LIMIT 500",
                (rs, i) -> new CostingDtos.CostCentre(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4)), t.getValue());
        List<CostingDtos.PayGroup> groups = jdbc.query("SELECT id, name, active FROM hr_pay_groups WHERE tenant_id = ? ORDER BY name LIMIT 500",
                (rs, i) -> new CostingDtos.PayGroup(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)), t.getValue());
        List<CostingDtos.Person> people = jdbc.query("""
                SELECT a.employee_id, e.first_name, e.last_name, a.cost_centre_id, c.code, a.pay_group_id, g.name, a.set_at
                  FROM hr_employee_assignment a
                  JOIN hr_employees e ON e.id = a.employee_id AND e.tenant_id = a.tenant_id
                  LEFT JOIN hr_cost_centres c ON c.id = a.cost_centre_id
                  LEFT JOIN hr_pay_groups g ON g.id = a.pay_group_id
                 WHERE a.tenant_id = ? ORDER BY e.last_name, e.first_name LIMIT 1000""",
                (rs, i) -> new CostingDtos.Person(rs.getObject(1, UUID.class), rs.getString(2) + " " + rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5),
                        rs.getObject(6, UUID.class), rs.getString(7), rs.getTimestamp(8).toInstant()), t.getValue());
        return new CostingDtos.View(centres, groups, people, NOTE);
    }

    @Transactional
    public CostingDtos.View addCostCentre(TenantId t, CostingDtos.AddCostCentre req, UUID actor) {
        String p = CostingRules.codeProblem(req.code());
        if (p == null) p = CostingRules.nameProblem(req.name());
        if (p != null) throw new IllegalArgumentException(p);
        String code = CostingRules.normaliseCode(req.code());
        Integer dup = jdbc.queryForObject("SELECT count(*) FROM hr_cost_centres WHERE tenant_id = ? AND lower(code) = lower(?)", Integer.class, t.getValue(), code);
        if (dup != null && dup > 0) throw new IllegalArgumentException("A cost centre with that code already exists.");
        jdbc.update("INSERT INTO hr_cost_centres (tenant_id, code, name, created_by) VALUES (?, ?, ?, ?)", t.getValue(), code, req.name().trim(), actor);
        return view(t);
    }

    @Transactional
    public CostingDtos.View addPayGroup(TenantId t, CostingDtos.AddPayGroup req, UUID actor) {
        String p = CostingRules.nameProblem(req.name());
        if (p != null) throw new IllegalArgumentException(p);
        Integer dup = jdbc.queryForObject("SELECT count(*) FROM hr_pay_groups WHERE tenant_id = ? AND lower(name) = lower(?)", Integer.class, t.getValue(), req.name().trim());
        if (dup != null && dup > 0) throw new IllegalArgumentException("A pay group with that name already exists.");
        jdbc.update("INSERT INTO hr_pay_groups (tenant_id, name, created_by) VALUES (?, ?, ?)", t.getValue(), req.name().trim(), actor);
        return view(t);
    }

    /** Nothing is ever deleted: a cost centre or group that is no longer used is switched off, so old runs still name it. */
    @Transactional
    public CostingDtos.View setCostCentreActive(TenantId t, UUID id, boolean active) {
        if (jdbc.update("UPDATE hr_cost_centres SET active = ? WHERE tenant_id = ? AND id = ?", active, t.getValue(), id) == 0)
            throw new IllegalArgumentException("That cost centre was not found.");
        return view(t);
    }

    @Transactional
    public CostingDtos.View setPayGroupActive(TenantId t, UUID id, boolean active) {
        if (jdbc.update("UPDATE hr_pay_groups SET active = ? WHERE tenant_id = ? AND id = ?", active, t.getValue(), id) == 0)
            throw new IllegalArgumentException("That pay group was not found.");
        return view(t);
    }

    @Transactional
    public CostingDtos.View assign(TenantId t, UUID employeeId, CostingDtos.Assign req, UUID actor) {
        String p = CostingRules.reasonProblem(req.reason());
        if (p != null) throw new IllegalArgumentException(p);
        Integer emp = jdbc.queryForObject("SELECT count(*) FROM hr_employees WHERE tenant_id = ? AND id = ?", Integer.class, t.getValue(), employeeId);
        if (emp == null || emp == 0) throw new IllegalArgumentException("That employee was not found.");
        if (req.costCentreId() != null && count("SELECT count(*) FROM hr_cost_centres WHERE tenant_id = ? AND id = ? AND active", t, req.costCentreId()) == 0)
            throw new IllegalArgumentException("Choose a cost centre that is in use.");
        if (req.payGroupId() != null && count("SELECT count(*) FROM hr_pay_groups WHERE tenant_id = ? AND id = ? AND active", t, req.payGroupId()) == 0)
            throw new IllegalArgumentException("Choose a pay group that is in use.");
        List<UUID[]> before = jdbc.query("SELECT cost_centre_id, pay_group_id FROM hr_employee_assignment WHERE tenant_id = ? AND employee_id = ?",
                (rs, i) -> new UUID[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}, t.getValue(), employeeId);
        UUID oldC = before.isEmpty() ? null : before.get(0)[0], oldG = before.isEmpty() ? null : before.get(0)[1];
        if (java.util.Objects.equals(oldC, req.costCentreId()) && java.util.Objects.equals(oldG, req.payGroupId()))
            throw new IllegalArgumentException("Nothing has changed.");
        if (req.costCentreId() == null && req.payGroupId() == null) {
            jdbc.update("DELETE FROM hr_employee_assignment WHERE tenant_id = ? AND employee_id = ?", t.getValue(), employeeId);
        } else {
            jdbc.update("""
                    INSERT INTO hr_employee_assignment (tenant_id, employee_id, cost_centre_id, pay_group_id, set_by, set_at) VALUES (?, ?, ?, ?, ?, NOW())
                    ON CONFLICT (tenant_id, employee_id) DO UPDATE SET cost_centre_id = EXCLUDED.cost_centre_id, pay_group_id = EXCLUDED.pay_group_id,
                        set_by = EXCLUDED.set_by, set_at = NOW()""", t.getValue(), employeeId, req.costCentreId(), req.payGroupId(), actor);
        }
        jdbc.update("""
                INSERT INTO hr_employee_assignment_history (tenant_id, employee_id, old_cost_centre_id, new_cost_centre_id, old_pay_group_id, new_pay_group_id, reason, changed_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", t.getValue(), employeeId, oldC, req.costCentreId(), oldG, req.payGroupId(), req.reason().trim(), actor);
        return view(t);
    }

    private int count(String sql, TenantId t, UUID id) {
        Integer n = jdbc.queryForObject(sql, Integer.class, t.getValue(), id);
        return n == null ? 0 : n;
    }

    // ---- used by payroll ----

    /** Runs, other than cancelled ones, that share a day with the period and would pay the same people (see {@link CostingRules#scopesClash}). */
    @Transactional(readOnly = true)
    public long overlapping(TenantId t, java.time.LocalDate start, java.time.LocalDate end, UUID payGroupId) {
        Long n = jdbc.queryForObject("""
                SELECT count(*) FROM hr_pay_runs r LEFT JOIN hr_pay_run_scope s ON s.tenant_id = r.tenant_id AND s.pay_run_id = r.id
                 WHERE r.tenant_id = ? AND r.status <> 'CANCELLED' AND r.period_start <= ? AND r.period_end >= ?
                   AND (s.pay_group_id IS NULL OR ?::uuid IS NULL OR s.pay_group_id = ?::uuid)""",
                Long.class, t.getValue(), end, start, payGroupId, payGroupId);
        return n == null ? 0 : n;
    }

    /** Limits a new run to a group. Refused when the group is not in use. */
    @Transactional
    public void limitRun(TenantId t, UUID payRunId, UUID payGroupId) {
        if (payGroupId == null) return;
        if (count("SELECT count(*) FROM hr_pay_groups WHERE tenant_id = ? AND id = ? AND active", t, payGroupId) == 0)
            throw new IllegalArgumentException("Choose a pay group that is in use.");
        jdbc.update("INSERT INTO hr_pay_run_scope (tenant_id, pay_run_id, pay_group_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING", t.getValue(), payRunId, payGroupId);
    }

    /** The members of the group a run is limited to, or null when the run covers everyone. */
    @Transactional(readOnly = true)
    public Set<UUID> membersLimit(TenantId t, UUID payRunId) {
        List<UUID> g = jdbc.query("SELECT pay_group_id FROM hr_pay_run_scope WHERE tenant_id = ? AND pay_run_id = ?", (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), payRunId);
        if (g.isEmpty()) return null;
        return new HashSet<>(jdbc.query("SELECT employee_id FROM hr_employee_assignment WHERE tenant_id = ? AND pay_group_id = ?",
                (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), g.get(0)));
    }

    /** Keeps each listed person's cost centre as it is now for this run, replacing any earlier snapshot of the run. */
    @Transactional
    public void snapshot(TenantId t, UUID payRunId, Collection<UUID> employeeIds) {
        jdbc.update("DELETE FROM hr_run_cost_centre WHERE tenant_id = ? AND pay_run_id = ?", t.getValue(), payRunId);
        if (employeeIds == null || employeeIds.isEmpty()) return;
        for (UUID id : employeeIds)
            jdbc.update("""
                    INSERT INTO hr_run_cost_centre (tenant_id, pay_run_id, employee_id, cost_centre_id)
                    SELECT tenant_id, ?, employee_id, cost_centre_id FROM hr_employee_assignment
                     WHERE tenant_id = ? AND employee_id = ? AND cost_centre_id IS NOT NULL""", payRunId, t.getValue(), id);
    }

    @Transactional(readOnly = true)
    public CostingDtos.Report report(TenantId t, UUID payRunId) {
        List<String> num = jdbc.query("SELECT pay_run_number FROM hr_pay_runs WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), payRunId);
        if (num.isEmpty()) throw new IllegalArgumentException("That pay run was not found.");
        List<CostingDtos.ReportLine> lines = jdbc.query("""
                SELECT cc.id, cc.code, COUNT(*), COALESCE(SUM(p.total_earnings),0), COALESCE(SUM(p.paye_amount + p.severance_tax),0),
                       COALESCE(SUM(p.uif_employee + p.uif_employer),0), COALESCE(SUM(p.sdl_amount),0), COALESCE(SUM(p.net_pay),0)
                  FROM hr_payslips p
                  LEFT JOIN hr_run_cost_centre c ON c.tenant_id = p.tenant_id AND c.pay_run_id = p.pay_run_id AND c.employee_id = p.employee_id
                  LEFT JOIN hr_cost_centres cc ON cc.id = c.cost_centre_id
                 WHERE p.tenant_id = ? AND p.pay_run_id = ?
                 GROUP BY cc.id, cc.code ORDER BY (cc.code IS NULL), cc.code""",
                (rs, i) -> new CostingDtos.ReportLine(rs.getObject(1, UUID.class), rs.getString(2) == null ? "No cost centre" : rs.getString(2), rs.getInt(3),
                        rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8)), t.getValue(), payRunId);
        return new CostingDtos.Report(payRunId, num.get(0), lines);
    }
}
