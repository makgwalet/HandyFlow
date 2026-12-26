package za.co.handyflow.platform.accountant.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class AccountantModuleRecords extends SqlModuleRecords {

    AccountantModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "accountant",
                records("clients", "acc_clients"), records("fee notes", "acc_fee_notes"), records("time entries", "acc_time_entries"),
                recurring("recurring services", "acc_service_schedules"), files("workpaper files", "acc_workpaper_files"));
    }
}
