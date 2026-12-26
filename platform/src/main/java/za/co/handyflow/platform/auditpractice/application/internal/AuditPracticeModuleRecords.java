package za.co.handyflow.platform.auditpractice.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class AuditPracticeModuleRecords extends SqlModuleRecords {

    AuditPracticeModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "auditpractice",
                records("clients", "ap_clients"), records("engagements", "ap_engagements"), records("workpapers", "ap_workpapers"),
                files("evidence files", "ap_evidence_files"));
    }
}
