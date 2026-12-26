package za.co.handyflow.platform.fleet.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class FleetModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    FleetModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "fleet",
                records("vehicles", "fleet_vehicles"), records("trips", "fleet_trips"), records("work orders", "fleet_work_orders"),
                files("vehicle documents", "fleet_vehicle_documents"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first vehicle", "/fleet", "FLEET_VEHICLE_MANAGE"); }
}
