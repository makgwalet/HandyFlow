package za.co.handyflow.platform.training.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class TrainingModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    TrainingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "training",
                records("courses", "training_courses"), records("sessions", "training_sessions"), records("enrolments", "training_enrollments"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first course", "/training", "TRAINING_MANAGE"); }
}
