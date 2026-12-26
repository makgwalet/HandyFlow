package za.co.handyflow.platform.supplychain.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class SupplyChainModuleRecords extends SqlModuleRecords {

    SupplyChainModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "supply_chain",
                records("suppliers", "sc_suppliers"), records("purchase orders", "sc_purchase_orders"), records("goods receipts", "sc_goods_receipts"));
    }
}
