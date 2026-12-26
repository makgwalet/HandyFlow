package za.co.handyflow.platform.compliancetender.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class ComplianceTenderModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    ComplianceTenderModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "compliancetender",
                records("registrations", "compliance_registrations"), records("documents", "compliance_documents"), records("deadlines", "compliance_deadlines"));
    }

    @Override
    public Task firstTask() { return new Task("Add a registration that expires, such as CIDB or B-BBEE", "/compliancetender", "COMPLIANCE_MANAGE"); }
}
