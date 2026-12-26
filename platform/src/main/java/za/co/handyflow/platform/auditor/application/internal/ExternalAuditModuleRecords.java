package za.co.handyflow.platform.auditor.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class ExternalAuditModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    ExternalAuditModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "externalaudit",
                records("engagements", "external_audit_engagements"));
    }

    @Override
    public Task firstTask() { return new Task("Open your first audit engagement", "/external-audit", "EXTERNAL_AUDIT_ENGAGEMENT_MANAGE"); }
}
