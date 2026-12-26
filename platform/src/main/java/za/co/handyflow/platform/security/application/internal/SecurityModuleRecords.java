package za.co.handyflow.platform.security.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class SecurityModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    SecurityModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "security",
                records("sites", "security_sites"), records("guards", "security_guards"), records("incidents", "security_incidents"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first site", "/security", "SECURITY_SITE_MANAGE"); }
}
