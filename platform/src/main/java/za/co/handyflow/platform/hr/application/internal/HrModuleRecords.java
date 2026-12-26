package za.co.handyflow.platform.hr.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class HrModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    HrModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "hr",
                records("employees", "hr_employees"), records("pay runs", "hr_pay_runs"), records("leave requests", "hr_leave_requests"),
                recurring("recurring earnings", "hr_recurring_earnings"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first employee", "/hr", "HR_MANAGE"); }
}
