package za.co.handyflow.platform.auditor.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class ExternalAuditModuleRecords extends SqlModuleRecords {

    ExternalAuditModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "externalaudit",
                records("engagements", "external_audit_engagements"));
    }
}
