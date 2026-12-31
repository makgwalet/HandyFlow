package za.co.handyflow.platform.payrollbureau.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** An employee with a payslip in a run that was finalised in the month, once however often paid. A run that was reversed does not count. The day of finalising, not the pay date, so that a run finished late is never missed. */
@Component
class PayrollBureauUsageMeter extends SqlUsageMeter {

    PayrollBureauUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "payrollbureau", "employee paid", "employees paid", false, """
                SELECT DISTINCT p.pay_employee_id FROM pay_payslips p JOIN pay_runs r ON r.id = p.pay_run_id AND r.tenant_id = p.tenant_id
                 WHERE p.tenant_id = :tenant AND r.status = 'FINALISED' AND r.finalised_at >= :from AND r.finalised_at < :to
                """);
    }
}
