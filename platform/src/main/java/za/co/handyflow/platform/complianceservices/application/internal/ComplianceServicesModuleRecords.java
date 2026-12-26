package za.co.handyflow.platform.complianceservices.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class ComplianceServicesModuleRecords extends SqlModuleRecords {

    ComplianceServicesModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "complianceservices",
                records("clients", "compliance_service_clients"), records("cases", "compliance_cases"), records("client tenders", "client_tenders"));
    }
}
