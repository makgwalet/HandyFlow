package za.co.handyflow.platform.contracting.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class ContractingModuleRecords extends SqlModuleRecords {

    ContractingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "contracting",
                records("contracts", "contracts"), files("contract attachments", "contract_attachments"));
    }
}
