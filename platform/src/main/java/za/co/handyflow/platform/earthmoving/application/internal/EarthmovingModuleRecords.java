package za.co.handyflow.platform.earthmoving.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class EarthmovingModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    EarthmovingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "earthmoving",
                records("machines", "earthmoving_assets"), records("operator logs", "earthmoving_operator_logs"), records("work orders", "earthmoving_work_orders"),
                recurring("maintenance plans", "earthmoving_maintenance_plans"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first machine", "/earthmoving", "EARTHMOVING_WRITE"); }
}
