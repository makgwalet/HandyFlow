package za.co.handyflow.platform.marketing.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class MarketingModuleRecords extends SqlModuleRecords {

    MarketingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "marketing",
                records("campaigns", "mkt_campaigns"), records("audiences", "mkt_segments"), recurring("journeys", "mkt_journeys"));
    }
}
