package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.ParentalClaimFactsRules;
import za.co.handyflow.platform.hr.domain.model.ParentalClaimFactsRules.Facts;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The fact sheet for one person's UIF parental, maternity or paternity claim. Holds an ID number: only in the file, never logged. */
@Service
@RequiredArgsConstructor
public class ParentalClaimFactsService {

    private final JdbcTemplate jdbc;
    private final HrEmployeeRepository employees;

    @Transactional(readOnly = true)
    public Facts build(TenantId tenantId, UUID employeeId, int months) {
        String bad = ParentalClaimFactsRules.monthsProblem(months);
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "INVALID_MONTHS");
        HrEmployee e = employees.findById(employeeId).filter(x -> tenantId.getValue().equals(x.getTenantId()))
                .orElseThrow(() -> new HandyFlowException("Employee not found", HttpStatus.NOT_FOUND, "EMPLOYEE_NOT_FOUND"));
        LocalDate today = BusinessTime.sastToday();
        LocalDate from = ParentalClaimFactsRules.payFrom(today, months);

        List<ParentalClaimFactsRules.Leave> leave = jdbc.query("""
                SELECT leave_type, start_date, end_date, days_requested, status FROM hr_leave_requests
                WHERE tenant_id = ? AND employee_id = ? AND leave_type IN ('MATERNITY','PATERNITY','PARENTAL') AND status IN ('PENDING','APPROVED')
                ORDER BY start_date
                """, (rs, i) -> new ParentalClaimFactsRules.Leave(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getDate(3).toLocalDate(), rs.getBigDecimal(4), rs.getString(5)),
                tenantId.getValue(), employeeId);

        List<ParentalClaimFactsRules.Pay> pay = jdbc.query("""
                SELECT r.period_start, r.period_end, r.pay_date, p.total_earnings, p.uif_employee, p.uif_employer
                FROM hr_payslips p JOIN hr_pay_runs r ON r.id = p.pay_run_id AND r.tenant_id = p.tenant_id
                WHERE p.tenant_id = ? AND p.employee_id = ? AND r.status IN ('FINALISED','COMPLETED') AND r.pay_date BETWEEN ? AND ?
                ORDER BY r.pay_date, r.period_start
                """, (rs, i) -> new ParentalClaimFactsRules.Pay(rs.getDate(1).toLocalDate(), rs.getDate(2).toLocalDate(), rs.getDate(3).toLocalDate(),
                        rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6)), tenantId.getValue(), employeeId, from, today);

        List<String> ref = jdbc.query("SELECT uif_reference FROM hr_uif_declaration_settings WHERE tenant_id = ?", (rs, i) -> rs.getString(1), tenantId.getValue());
        return new Facts(e.getEmployeeNumber(), e.getLastName(), e.getFirstName(), e.getIdNumber(), e.getPassportNumber(), e.getStartDate(),
                ref.isEmpty() ? null : ref.get(0), months, from, today, leave, pay);
    }

    public String csv(TenantId tenantId, UUID employeeId, int months) { return ParentalClaimFactsRules.csv(build(tenantId, employeeId, months)); }

    public String filename(TenantId tenantId, UUID employeeId) {
        return ParentalClaimFactsRules.filename(employees.findById(employeeId).filter(x -> tenantId.getValue().equals(x.getTenantId())).map(HrEmployee::getEmployeeNumber).orElse(null));
    }
}
