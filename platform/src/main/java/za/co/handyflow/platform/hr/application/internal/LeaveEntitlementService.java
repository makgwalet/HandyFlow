package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.AttendanceRules;
import za.co.handyflow.platform.hr.domain.model.LeaveEntitlementRules;
import za.co.handyflow.platform.hr.domain.model.LeaveEntitlementRules.Figures;
import za.co.handyflow.platform.hr.dto.LeaveEntitlementDtos;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Leave entitlement figures: a company's, and an employee's own. With nothing set the standard 15 / 30 / 3 days apply, so nothing changes until
 * someone sets a figure. Also the company's switch to count leave days from each person's assigned work schedule (off until chosen).
 * Every change is kept with who and why. Figures lowered later do not take days back from the ledger.
 */
@Service
@RequiredArgsConstructor
public class LeaveEntitlementService {

    static final String NOTE = "Blank means the standard (15 annual days a year, 30 sick days in 36 months, 3 family days). A change applies to leave earned from now on; "
            + "days already on the ledger stay until HR adjusts them. Which figure is right for a person depends on their contract and working week: ask your labour adviser.";

    private final JdbcTemplate jdbc;

    private static Figures figures(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Figures(rs.getBigDecimal("annual_days"), rs.getBigDecimal("sick_days"), rs.getBigDecimal("family_days"));
    }

    @Transactional(readOnly = true)
    public Figures company(TenantId tenantId) {
        List<Figures> l = jdbc.query("SELECT annual_days, sick_days, family_days FROM hr_leave_entitlement_company WHERE tenant_id = ?",
                (rs, i) -> figures(rs), tenantId.getValue());
        return l.isEmpty() ? Figures.NONE : l.get(0);
    }

    @Transactional(readOnly = true)
    public boolean countBySchedule(TenantId tenantId) {
        List<Boolean> l = jdbc.query("SELECT count_by_schedule FROM hr_leave_entitlement_company WHERE tenant_id = ?",
                (rs, i) -> rs.getBoolean(1), tenantId.getValue());
        return !l.isEmpty() && l.get(0);
    }

    /** What is in force for one employee: their own figures, else the company's, else the standard. */
    @Transactional(readOnly = true)
    public Figures inForce(TenantId tenantId, UUID employeeId) {
        List<Figures> own = jdbc.query("SELECT annual_days, sick_days, family_days FROM hr_leave_entitlement_employee WHERE tenant_id = ? AND employee_id = ?",
                (rs, i) -> figures(rs), tenantId.getValue(), employeeId);
        return LeaveEntitlementRules.resolve(own.isEmpty() ? null : own.get(0), company(tenantId));
    }

    /**
     * The weekdays this employee works, from the schedule assigned to them, when the company counts leave days by schedule. Null when the
     * switch is off or the employee has no schedule assigned: leave days are then Monday to Friday, as before.
     */
    @Transactional(readOnly = true)
    public Set<DayOfWeek> workDays(TenantId tenantId, UUID employeeId) {
        if (!countBySchedule(tenantId)) return null;
        List<String> l = jdbc.query("""
                SELECT s.days FROM hr_employee_schedules a JOIN hr_work_schedules s ON s.id = a.schedule_id AND s.tenant_id = a.tenant_id
                 WHERE a.tenant_id = ? AND a.employee_id = ?""", (rs, i) -> rs.getString(1), tenantId.getValue(), employeeId);
        if (l.isEmpty() || l.get(0) == null) return null;
        Set<DayOfWeek> days = AttendanceRules.parseDays(l.get(0));
        return days == null || days.isEmpty() ? null : days;
    }

    @Transactional(readOnly = true)
    public LeaveEntitlementDtos.View view(TenantId tenantId) {
        Figures c = company(tenantId);
        Object[] meta = jdbc.query("SELECT count_by_schedule, set_at FROM hr_leave_entitlement_company WHERE tenant_id = ?",
                rs -> rs.next() ? new Object[]{rs.getBoolean(1), rs.getTimestamp(2).toInstant()} : new Object[]{false, null}, tenantId.getValue());
        LeaveEntitlementDtos.Company company = new LeaveEntitlementDtos.Company(c.annual(), c.sick(), c.family(), (Boolean) meta[0], (java.time.Instant) meta[1]);
        List<LeaveEntitlementDtos.Person> people = new ArrayList<>();
        jdbc.query("""
                SELECT x.employee_id, e.first_name, e.last_name, x.annual_days, x.sick_days, x.family_days, x.set_at
                  FROM hr_leave_entitlement_employee x JOIN hr_employees e ON e.id = x.employee_id AND e.tenant_id = x.tenant_id
                 WHERE x.tenant_id = ? ORDER BY e.last_name, e.first_name LIMIT 500""", rs -> {
            Figures own = figures(rs);
            Figures eff = LeaveEntitlementRules.resolve(own, c);
            people.add(new LeaveEntitlementDtos.Person(rs.getObject("employee_id", UUID.class), rs.getString("first_name") + " " + rs.getString("last_name"),
                    own.annual(), own.sick(), own.family(), eff.annual(), eff.sick(), eff.family(), rs.getTimestamp("set_at").toInstant()));
        }, tenantId.getValue());
        return new LeaveEntitlementDtos.View(company, people, NOTE);
    }

    @Transactional
    public LeaveEntitlementDtos.View setCompany(TenantId tenantId, BigDecimal annual, BigDecimal sick, BigDecimal family, Boolean countBySchedule, String reason, UUID actor) {
        Figures f = scaled(annual, sick, family);
        check(f, reason, actor);
        Figures before = company(tenantId);
        boolean beforeSwitch = countBySchedule(tenantId);
        boolean sw = countBySchedule == null ? beforeSwitch : countBySchedule;
        jdbc.update("""
                INSERT INTO hr_leave_entitlement_company (tenant_id, annual_days, sick_days, family_days, count_by_schedule, set_by, set_at)
                VALUES (?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (tenant_id) DO UPDATE SET annual_days = EXCLUDED.annual_days, sick_days = EXCLUDED.sick_days,
                    family_days = EXCLUDED.family_days, count_by_schedule = EXCLUDED.count_by_schedule, set_by = EXCLUDED.set_by, set_at = NOW()""",
                tenantId.getValue(), f.annual(), f.sick(), f.family(), sw, actor);
        history(tenantId, null, "COMPANY", text(before) + ", count by schedule " + beforeSwitch, text(f) + ", count by schedule " + sw, reason, actor);
        return view(tenantId);
    }

    @Transactional
    public LeaveEntitlementDtos.View setEmployee(TenantId tenantId, UUID employeeId, BigDecimal annual, BigDecimal sick, BigDecimal family, String reason, UUID actor) {
        Figures f = scaled(annual, sick, family);
        check(f, reason, actor);
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM hr_employees WHERE tenant_id = ? AND id = ?", Integer.class, tenantId.getValue(), employeeId);
        if (exists == null || exists == 0) throw new IllegalArgumentException("That employee was not found.");
        List<Figures> old = jdbc.query("SELECT annual_days, sick_days, family_days FROM hr_leave_entitlement_employee WHERE tenant_id = ? AND employee_id = ?",
                (rs, i) -> figures(rs), tenantId.getValue(), employeeId);
        Figures before = old.isEmpty() ? Figures.NONE : old.get(0);
        if (f.isEmpty()) {
            jdbc.update("DELETE FROM hr_leave_entitlement_employee WHERE tenant_id = ? AND employee_id = ?", tenantId.getValue(), employeeId);
        } else {
            jdbc.update("""
                    INSERT INTO hr_leave_entitlement_employee (tenant_id, employee_id, annual_days, sick_days, family_days, set_by, set_at)
                    VALUES (?, ?, ?, ?, ?, ?, NOW())
                    ON CONFLICT (tenant_id, employee_id) DO UPDATE SET annual_days = EXCLUDED.annual_days, sick_days = EXCLUDED.sick_days,
                        family_days = EXCLUDED.family_days, set_by = EXCLUDED.set_by, set_at = NOW()""",
                    tenantId.getValue(), employeeId, f.annual(), f.sick(), f.family(), actor);
        }
        history(tenantId, employeeId, "EMPLOYEE", text(before), text(f), reason, actor);
        return view(tenantId);
    }

    private static void check(Figures f, String reason, UUID actor) {
        String p = LeaveEntitlementRules.problem(f);
        if (p != null) throw new IllegalArgumentException(p);
        String r = LeaveEntitlementRules.reasonProblem(reason);
        if (r != null) throw new IllegalArgumentException(r);
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
    }

    private static Figures scaled(BigDecimal a, BigDecimal s, BigDecimal f) {
        return new Figures(two(a), two(s), two(f));
    }

    private static BigDecimal two(BigDecimal v) { return v == null ? null : v.setScale(2, RoundingMode.HALF_UP); }

    private static String text(Figures f) { return LeaveEntitlementRules.describe(f); }

    private void history(TenantId tenantId, UUID employeeId, String scope, String oldValues, String newValues, String reason, UUID actor) {
        jdbc.update("""
                INSERT INTO hr_leave_entitlement_history (tenant_id, employee_id, scope, old_values, new_values, reason, changed_by) VALUES (?, ?, ?, ?, ?, ?, ?)""",
                tenantId.getValue(), employeeId, scope, oldValues, newValues, reason.trim(), actor);
    }
}
