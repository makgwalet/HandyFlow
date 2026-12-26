package za.co.handyflow.platform.internalaudit.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class InternalAuditModuleRecords extends SqlModuleRecords {

    InternalAuditModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "internal-audit",
                records("risks", "audit_risks"), records("engagements", "audit_engagements"), records("findings", "audit_findings"),
                files("workpaper files", "audit_workpaper_files"));
    }
}
