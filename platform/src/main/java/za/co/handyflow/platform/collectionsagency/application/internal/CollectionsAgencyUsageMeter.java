package za.co.handyflow.platform.collectionsagency.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** An active collector, also one without a sign-in. */
@Component
class CollectionsAgencyUsageMeter extends SqlUsageMeter {

    CollectionsAgencyUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "collectionsagency", "collector", "collectors", true, """
                SELECT user_id FROM collagency_collectors WHERE tenant_id = :tenant AND active AND deleted_at IS NULL AND created_at < :to
                """);
    }
}
