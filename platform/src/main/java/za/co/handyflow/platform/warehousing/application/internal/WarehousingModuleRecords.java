package za.co.handyflow.platform.warehousing.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class WarehousingModuleRecords extends SqlModuleRecords {

    WarehousingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "warehousing",
                records("clients", "whse_clients"), records("items", "whse_items"), records("inbound shipments", "whse_inbound_shipments"),
                records("outbound orders", "whse_outbound_orders"));
    }
}
