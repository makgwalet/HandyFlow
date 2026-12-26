package za.co.handyflow.platform.legalcompliance.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class LegalComplianceModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    LegalComplianceModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "legalcompliance",
                records("obligations", "legalcompliance_regulatory_obligations"), records("matters", "legalcompliance_litigation_matters"), records("incidents", "legalcompliance_incidents"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first obligation", "/legalcompliance", "LEGALCOMPLIANCE_CONTROL_MANAGE"); }
}
