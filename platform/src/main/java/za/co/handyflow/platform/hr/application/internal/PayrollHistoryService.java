package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What each person was paid in earlier runs, read for a whole company at once. A pay run used to ask for this one person at a time, three to seven
 * questions per payslip; these give the same figures in one question each. The conditions are the ones the payslip queries have always used, and a
 * run being calculated never counts itself. Read-only; nothing here changes a payslip.
 */
@Service
@RequiredArgsConstructor
public class PayrollHistoryService {

    /** Year to date before this payslip: earnings, PAYE and employee UIF of the person's other payslips in the tax year, cancelled runs left out. */
    public record Ytd(BigDecimal gross, BigDecimal paye, BigDecimal uif) {
        public static final Ytd NONE = new Ytd(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /** Regular taxable pay and the PAYE on it from earlier runs of the tax year paid on or before the date. */
    public record Regular(BigDecimal taxable, BigDecimal paye) {
        public static final Regular NONE = new Regular(BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Map<UUID, Ytd> ytd(TenantId t, int taxYear) {
        Map<UUID, Ytd> m = new HashMap<>();
        jdbc.query("""
                SELECT p.employee_id, COALESCE(SUM(p.total_earnings),0), COALESCE(SUM(p.paye_amount),0), COALESCE(SUM(p.uif_employee),0)
                  FROM hr_payslips p
                 WHERE p.tenant_id = ? AND p.tax_year = ?
                   AND p.pay_run_id NOT IN (SELECT r.id FROM hr_pay_runs r WHERE r.status = 'CANCELLED')
                 GROUP BY p.employee_id""",
                rs -> { m.put(rs.getObject(1, UUID.class), new Ytd(rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4))); },
                t.getValue(), taxYear);
        return m;
    }

    @Transactional(readOnly = true)
    public Map<UUID, Regular> regular(TenantId t, int taxYear, LocalDate before, UUID exceptRunId) {
        Map<UUID, Regular> m = new HashMap<>();
        jdbc.query("""
                SELECT p.employee_id, COALESCE(SUM(p.regular_taxable),0), COALESCE(SUM(p.paye_regular),0)
                  FROM hr_payslips p
                 WHERE p.tenant_id = ? AND p.tax_year = ?
                   AND p.pay_run_id IN (SELECT r.id FROM hr_pay_runs r WHERE r.status <> 'CANCELLED' AND r.pay_date <= ? AND r.id <> ?)
                 GROUP BY p.employee_id""",
                rs -> { m.put(rs.getObject(1, UUID.class), new Regular(rs.getBigDecimal(2), rs.getBigDecimal(3))); },
                t.getValue(), taxYear, before, exceptRunId);
        return m;
    }

    /** Qualifying incentive months already used in runs paid before the date. */
    @Transactional(readOnly = true)
    public Map<UUID, Long> etiMonthsBefore(TenantId t, LocalDate before) {
        Map<UUID, Long> m = new HashMap<>();
        jdbc.query("""
                SELECT p.employee_id, COUNT(*) FROM hr_payslips p
                 WHERE p.tenant_id = ? AND p.eti_month IS NOT NULL
                   AND p.pay_run_id IN (SELECT r.id FROM hr_pay_runs r WHERE r.status <> 'CANCELLED' AND r.pay_date < ?)
                 GROUP BY p.employee_id""",
                rs -> { m.put(rs.getObject(1, UUID.class), rs.getLong(2)); }, t.getValue(), before);
        return m;
    }

    /** Incentive already claimed in other runs whose period ends within the month. */
    @Transactional(readOnly = true)
    public Map<UUID, Long> etiClaimedInMonth(TenantId t, LocalDate monthStart, LocalDate monthEnd, UUID exceptRunId) {
        Map<UUID, Long> m = new HashMap<>();
        jdbc.query("""
                SELECT p.employee_id, COUNT(*) FROM hr_payslips p
                 WHERE p.tenant_id = ? AND p.eti_month IS NOT NULL
                   AND p.pay_run_id IN (SELECT r.id FROM hr_pay_runs r WHERE r.status <> 'CANCELLED' AND r.id <> ? AND r.period_end >= ? AND r.period_end <= ?)
                 GROUP BY p.employee_id""",
                rs -> { m.put(rs.getObject(1, UUID.class), rs.getLong(2)); }, t.getValue(), exceptRunId, monthStart, monthEnd);
        return m;
    }
}
