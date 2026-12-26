package za.co.handyflow.platform.clinic.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class ClinicModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    ClinicModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "clinic",
                records("patients", "clinic_patients"), records("appointments", "clinic_appointments"), records("consultations", "clinic_consultations"),
                files("patient documents", "clinic_patient_documents"));
    }

    @Override
    public Task firstTask() { return new Task("Register your first patient", "/clinic", "CLINIC_PATIENT_CREATE"); }
}
