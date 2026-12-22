package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.TravelElectionRules;
import za.co.handyflow.platform.hr.dto.TravelElectionDtos;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An employee's own taxable share of their travel allowance. With no share set, the tax year's share applies, so nothing changes until someone
 * sets one. Each change is kept with who and why, and the history cannot be edited.
 */
@Service
@RequiredArgsConstructor
public class TravelElectionService {

    static final String NOTE = "Blank means the tax year's share applies. A share set here is used for that person in every pay run calculated from now on; "
            + "pay runs already calculated keep their figures until they are recalculated. Which share is right depends on how the allowance is paid and used: "
            + "ask your payroll or tax adviser.";

    private final JdbcTemplate jdbc;

    /** Each employee's own share as a fraction, for one pay run. */
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> shares(TenantId tenantId) {
        Map<UUID, BigDecimal> m = new HashMap<>();
        jdbc.query("SELECT employee_id, taxable_pct FROM hr_travel_election WHERE tenant_id = ?",
                rs -> { m.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); }, tenantId.getValue());
        return m;
    }

    @Transactional(readOnly = true)
    public TravelElectionDtos.View view(TenantId tenantId) {
        List<TravelElectionDtos.Person> people = new ArrayList<>();
        jdbc.query("""
                SELECT x.employee_id, e.first_name, e.last_name, e.travel_allowance, x.taxable_pct, x.set_at
                  FROM hr_travel_election x JOIN hr_employees e ON e.id = x.employee_id AND e.tenant_id = x.tenant_id
                 WHERE x.tenant_id = ? ORDER BY e.last_name, e.first_name LIMIT 500""", rs -> {
            people.add(new TravelElectionDtos.Person(rs.getObject("employee_id", UUID.class), rs.getString("first_name") + " " + rs.getString("last_name"),
                    rs.getBigDecimal("travel_allowance"), TravelElectionRules.toPercent(rs.getBigDecimal("taxable_pct")), rs.getTimestamp("set_at").toInstant()));
        }, tenantId.getValue());
        return new TravelElectionDtos.View(people, NOTE);
    }

    @Transactional
    public TravelElectionDtos.View set(TenantId tenantId, UUID employeeId, BigDecimal taxablePercent, String reason, UUID actor) {
        String problem = TravelElectionRules.percentProblem(taxablePercent);
        if (problem == null) problem = TravelElectionRules.reasonProblem(reason);
        if (problem != null) throw new IllegalArgumentException(problem);
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM hr_employees WHERE tenant_id = ? AND id = ?", Integer.class, tenantId.getValue(), employeeId);
        if (exists == null || exists == 0) throw new IllegalArgumentException("That employee was not found.");
        BigDecimal before = shares(tenantId).get(employeeId);
        BigDecimal after = TravelElectionRules.toFraction(taxablePercent);
        if (after == null) {
            jdbc.update("DELETE FROM hr_travel_election WHERE tenant_id = ? AND employee_id = ?", tenantId.getValue(), employeeId);
        } else {
            jdbc.update("""
                    INSERT INTO hr_travel_election (tenant_id, employee_id, taxable_pct, set_by, set_at) VALUES (?, ?, ?, ?, NOW())
                    ON CONFLICT (tenant_id, employee_id) DO UPDATE SET taxable_pct = EXCLUDED.taxable_pct, set_by = EXCLUDED.set_by, set_at = NOW()""",
                    tenantId.getValue(), employeeId, after, actor);
        }
        jdbc.update("INSERT INTO hr_travel_election_history (tenant_id, employee_id, old_pct, new_pct, reason, changed_by) VALUES (?, ?, ?, ?, ?, ?)",
                tenantId.getValue(), employeeId, before, after, reason.trim(), actor);
        return view(tenantId);
    }
}
