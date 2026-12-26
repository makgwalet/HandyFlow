package za.co.handyflow.platform.expenses.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class ExpensesModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    ExpensesModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "expenses",
                records("expense claims", "expense_claims"));
    }

    @Override
    public Task firstTask() { return new Task("Capture your first expense claim", "/expenses", "EXPENSES_MANAGE"); }
}
