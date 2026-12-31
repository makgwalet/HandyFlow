package za.co.handyflow.platform.debtcollection.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** A case that is being worked on, disputed and handed-over ones included. */
@Component
class DebtCollectionUsageMeter extends SqlUsageMeter {

    DebtCollectionUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "debtcollection", "managed case", "managed cases", false, """
                SELECT id FROM debtcollection_cases WHERE tenant_id = :tenant AND status NOT IN ('SETTLED', 'WRITTEN_OFF', 'CLOSED') AND deleted_at IS NULL AND created_at < :to
                """);
    }
}
