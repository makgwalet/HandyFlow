package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.CoidaEarningsRules;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.hr.dto.CoidaEarningsDtos;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * The Compensation Fund earnings worksheet (HR audit 3.14): what was paid to each person in the period, from the finalised and completed pay runs paid in it.
 * The Fund's maximum per person is given by the caller. Holds ID numbers only in the file, never in the screen answer; nothing is logged.
 */
@Service
@RequiredArgsConstructor
public class CoidaEarningsService {

    private final JdbcTemplate jdbc;
    private final HrEmployeeRepository employees;

    public record Built(CoidaEarningsRules.Result result, List<String> notes) {}

    @Transactional(readOnly = true)
    public Built build(TenantId tenantId, int endYear, BigDecimal cap) {
        String bad = CoidaEarningsRules.yearProblem(endYear);
        if (bad == null) bad = CoidaEarningsRules.capProblem(cap);
        if (bad != null) throw new IllegalArgumentException(bad);
        LocalDate from = CoidaEarningsRules.periodStart(endYear), to = CoidaEarningsRules.periodEnd(endYear);

        Map<UUID, BigDecimal> paid = new LinkedHashMap<>();
        jdbc.query("""
                SELECT p.employee_id, SUM(p.total_earnings) AS earnings
                FROM hr_payslips p JOIN hr_pay_runs r ON r.id = p.pay_run_id AND r.tenant_id = p.tenant_id
                WHERE p.tenant_id = ? AND r.status IN ('FINALISED','COMPLETED') AND r.pay_date BETWEEN ? AND ?
                GROUP BY p.employee_id
                """, rs -> { paid.put(rs.getObject("employee_id", UUID.class), rs.getBigDecimal("earnings")); }, tenantId.getValue(), from, to);

        Map<YearMonth, Integer> perMonth = new HashMap<>();
        jdbc.query("""
                SELECT to_char(r.pay_date, 'YYYY-MM') AS ym, COUNT(DISTINCT p.employee_id) AS n
                FROM hr_payslips p JOIN hr_pay_runs r ON r.id = p.pay_run_id AND r.tenant_id = p.tenant_id
                WHERE p.tenant_id = ? AND r.status IN ('FINALISED','COMPLETED') AND r.pay_date BETWEEN ? AND ?
                GROUP BY 1
                """, rs -> { perMonth.put(YearMonth.parse(rs.getString("ym")), rs.getInt("n")); }, tenantId.getValue(), from, to);
        List<Integer> counts = new ArrayList<>();
        for (YearMonth m : CoidaEarningsRules.months(endYear)) counts.add(perMonth.getOrDefault(m, 0));

        Map<UUID, HrEmployee> byId = new HashMap<>();
        for (HrEmployee e : employees.findAllById(paid.keySet())) if (tenantId.getValue().equals(e.getTenantId())) byId.put(e.getId(), e);
        List<CoidaEarningsRules.Person> people = new ArrayList<>();
        paid.forEach((id, earned) -> {
            HrEmployee e = byId.get(id);
            people.add(new CoidaEarningsRules.Person(e == null ? "" : e.getEmployeeNumber(), e == null ? "(not found)" : e.getLastName(), e == null ? "" : e.getFirstName(),
                    e == null ? null : e.getIdNumber(), e == null ? null : e.getPassportNumber(), earned));
        });
        people.sort(Comparator.comparing((CoidaEarningsRules.Person p) -> String.valueOf(p.lastName()).toLowerCase()).thenComparing(p -> String.valueOf(p.firstName()).toLowerCase()));

        List<String> notes = new ArrayList<>(List.of(
                "A worksheet from the finalised pay runs paid between " + from + " and " + to + ". It is not the Compensation Fund's form.",
                "Everyone paid is counted. Directors of a company and members of a close corporation are left out of the return: take them out by hand, HR does not mark them.",
                "Earnings are what the payslips show as total earnings (pay in place of notice, leave paid out and bonuses included; benefits that were not paid in cash are not). " +
                        "Which payments the Fund counts is for your adviser or the Fund to confirm.",
                "The form takes whole rand and the maximum is the Fund's figure for the year, which you entered. Check both against the Fund's notice before you submit."));
        return new Built(CoidaEarningsRules.build(people, cap, counts), notes);
    }

    public CoidaEarningsDtos.Worksheet screen(TenantId tenantId, int endYear, BigDecimal cap) {
        Built b = build(tenantId, endYear, cap);
        var r = b.result();
        List<CoidaEarningsDtos.Line> lines = r.rows().stream().map(w -> new CoidaEarningsDtos.Line(w.employeeNumber(),
                (w.firstName() == null ? "" : w.firstName() + " ") + (w.lastName() == null ? "" : w.lastName()), w.earnings(), w.counted(), w.overMaximum(), w.check())).toList();
        return new CoidaEarningsDtos.Worksheet(endYear, CoidaEarningsRules.periodStart(endYear), CoidaEarningsRules.periodEnd(endYear), cap, r.people(), r.overMaximum(),
                r.totalPaid(), r.totalCounted(), r.averageEmployees(), lines, b.notes());
    }

    public String csv(TenantId tenantId, int endYear, BigDecimal cap) {
        return CoidaEarningsRules.csv(build(tenantId, endYear, cap).result(), endYear);
    }
}
