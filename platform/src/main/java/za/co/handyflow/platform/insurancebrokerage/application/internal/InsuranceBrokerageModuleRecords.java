package za.co.handyflow.platform.insurancebrokerage.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class InsuranceBrokerageModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    InsuranceBrokerageModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "insurancebrokerage",
                records("clients", "insbrok_clients"), records("policies", "insbrok_policies"), records("claims", "insbrok_claims"),
                files("policy documents", "insbrok_policy_documents"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first client", "/insurance-brokerage", "INSURANCEBROKERAGE_MANAGE"); }
}
