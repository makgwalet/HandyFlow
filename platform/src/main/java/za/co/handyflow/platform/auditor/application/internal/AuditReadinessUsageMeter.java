package za.co.handyflow.platform.auditor.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** An audit counts on the day it is started, for twelve months. Reopening one for corrections does not count again. */
@Component
class AuditReadinessUsageMeter extends SqlUsageMeter {

    AuditReadinessUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "externalaudit", "audit in 12 months", "audits in 12 months", false, """
                SELECT id FROM external_audit_engagements WHERE tenant_id = :tenant AND status <> 'PLANNED' AND started_at < :to AND started_at >= CAST(:to AS timestamptz) - interval '1 year'
                """);
    }
}
