package za.co.handyflow.platform.payrollbureau.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class PayrollBureauModuleRecords extends SqlModuleRecords {

    PayrollBureauModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "payrollbureau",
                records("clients", "pay_clients"), records("employees", "pay_employees"), records("pay runs", "pay_runs"));
    }
}
