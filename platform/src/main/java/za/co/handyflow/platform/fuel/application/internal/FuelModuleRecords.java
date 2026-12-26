package za.co.handyflow.platform.fuel.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class FuelModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    FuelModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "fuel",
                records("tanks", "fuel_tanks"), records("deliveries", "fuel_deliveries"), records("sales orders", "fuel_sales_orders"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first tank", "/fuel", "FUEL_CONFIGURATION_MANAGE"); }
}
