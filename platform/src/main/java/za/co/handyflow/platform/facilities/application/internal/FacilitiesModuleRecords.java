package za.co.handyflow.platform.facilities.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class FacilitiesModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    FacilitiesModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "facilities",
                records("sites", "facility_sites"), records("assets", "facility_assets"), records("work orders", "facility_work_orders"),
                recurring("planned maintenance schedules", "facility_ppm_schedules"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first site", "/facilities", "FACILITIES_MANAGE"); }
}
