package za.co.handyflow.platform.insurance.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class InsuranceModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    InsuranceModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "insurance",
                records("policies", "ins_policies"), records("claims", "ins_claims"), files("policy documents", "ins_policy_documents"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first policy", "/insurance", "INSURANCE_POLICY_MANAGE"); }
}
