package za.co.handyflow.platform.debtcollection.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class DebtCollectionModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    DebtCollectionModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "debtcollection",
                records("cases", "debtcollection_cases"), records("payment plans", "debtcollection_payment_plans"), records("contact notes", "debtcollection_contact_logs"));
    }

    @Override
    public Task firstTask() { return new Task("Open your first case", "/debtcollection", "DEBTCOLLECTION_MANAGE"); }
}
