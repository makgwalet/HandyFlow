package za.co.handyflow.platform.agriculture.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class AgricultureModuleRecords extends SqlModuleRecords {

    AgricultureModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "agriculture",
                records("farms", "ag_farms"), records("animals", "ag_animals"), records("crop cycles", "ag_crop_cycles"),
                records("stock movements", "ag_stock_movements"));
    }
}
