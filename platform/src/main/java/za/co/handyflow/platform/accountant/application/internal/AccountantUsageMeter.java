package za.co.handyflow.platform.accountant.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** A client that is not archived, paused or closed. A client without a stage is active. */
@Component
class AccountantUsageMeter extends SqlUsageMeter {

    AccountantUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "accountant", "active client", "active clients", false, """
                SELECT c.id FROM acc_clients c LEFT JOIN acc_client_lifecycle l ON l.client_id = c.id AND l.tenant_id = c.tenant_id
                 WHERE c.tenant_id = :tenant AND c.active AND c.deleted_at IS NULL AND c.created_at < :to AND COALESCE(l.stage, 'ACTIVE') NOT IN ('PAUSED', 'CLOSED')
                """);
    }
}
