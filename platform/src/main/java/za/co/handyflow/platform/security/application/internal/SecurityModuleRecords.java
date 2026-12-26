package za.co.handyflow.platform.security.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class SecurityModuleRecords extends SqlModuleRecords {

    SecurityModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "security",
                records("sites", "security_sites"), records("guards", "security_guards"), records("incidents", "security_incidents"));
    }
}
