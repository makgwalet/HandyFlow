package za.co.handyflow.platform.contracting.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class ContractingModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    ContractingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "contracting",
                records("contracts", "contracts"), files("contract attachments", "contract_attachments"));
    }

    @Override
    public Task firstTask() { return new Task("Create your first contract", "/contracts", "CONTRACTS_MANAGE"); }
}
