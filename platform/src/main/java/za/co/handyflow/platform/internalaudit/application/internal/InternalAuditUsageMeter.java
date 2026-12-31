package za.co.handyflow.platform.internalaudit.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** Somebody on the team of an audit that is running. Rights alone do not take a seat: an owner has them all, and people who answer findings have some. */
@Component
class InternalAuditUsageMeter extends SqlUsageMeter {

    InternalAuditUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "internal-audit", "auditor", "auditors", true, """
                SELECT DISTINCT a.user_id FROM audit_engagement_assignments a JOIN audit_engagements e ON e.id = a.engagement_id AND e.tenant_id = a.tenant_id
                 WHERE a.tenant_id = :tenant AND e.status IN ('FIELDWORK', 'REPORTING') AND a.assigned_at < :to
                """);
    }
}
