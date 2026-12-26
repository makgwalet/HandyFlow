package za.co.handyflow.platform.pos.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class PosModuleRecords extends SqlModuleRecords {

    PosModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "pos",
                records("sales", "pos_transactions"), records("stock items", "pos_stock_items"), records("purchase orders", "pos_purchase_orders"));
    }
}
