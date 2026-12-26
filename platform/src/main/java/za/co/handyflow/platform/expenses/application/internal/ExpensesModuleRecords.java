package za.co.handyflow.platform.expenses.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class ExpensesModuleRecords extends SqlModuleRecords {

    ExpensesModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "expenses",
                records("expense claims", "expense_claims"));
    }
}
