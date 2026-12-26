package za.co.handyflow.platform.legalcompliance.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class LegalComplianceModuleRecords extends SqlModuleRecords {

    LegalComplianceModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "legalcompliance",
                records("obligations", "legalcompliance_regulatory_obligations"), records("matters", "legalcompliance_litigation_matters"), records("incidents", "legalcompliance_incidents"));
    }
}
