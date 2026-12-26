package za.co.handyflow.platform.facilitiesmanagement.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class FacilitiesManagementModuleRecords extends SqlModuleRecords {

    FacilitiesManagementModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "facilitiesmanagement",
                records("clients", "fm_clients"), records("sites", "fm_sites"), records("work orders", "fm_work_orders"),
                records("invoices", "fm_invoices"), recurring("planned maintenance schedules", "fm_ppm_schedules"));
    }
}
