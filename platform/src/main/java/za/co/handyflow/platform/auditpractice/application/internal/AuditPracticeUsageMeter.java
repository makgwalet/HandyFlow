package za.co.handyflow.platform.auditpractice.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** An active member of the firm. Somebody who may only read for an inspection does not take a seat. */
@Component
class AuditPracticeUsageMeter extends SqlUsageMeter {

    AuditPracticeUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "auditpractice", "practitioner", "practitioners", true, """
                SELECT DISTINCT user_id FROM ap_members WHERE tenant_id = :tenant AND active AND role <> 'READ_ONLY_INSPECTOR'
                """);
    }
}
