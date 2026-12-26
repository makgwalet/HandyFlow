package za.co.handyflow.platform.trainingprovider.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class TrainingProviderModuleRecords extends SqlModuleRecords {

    TrainingProviderModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "trainingprovider",
                records("clients", "trainprov_clients"), records("learners", "trainprov_learners"), records("courses", "trainprov_courses"),
                records("certificates", "trainprov_certificates"));
    }
}
