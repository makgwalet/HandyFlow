package za.co.handyflow.platform.creative.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class CreativeModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    CreativeModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "creative",
                records("jobs", "cre_jobs"), records("proofs", "cre_proofs"), records("enquiries", "cre_enquiries"),
                recurring("retainers", "cre_retainers"), files("asset versions", "cre_asset_versions"));
    }

    @Override
    public Task firstTask() { return new Task("Create your first job", "/creative", "CREATIVE_MANAGE"); }
}
