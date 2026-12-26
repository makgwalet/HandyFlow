package za.co.handyflow.platform.property.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class PropertyModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    PropertyModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "property",
                records("properties", "properties"), records("units", "property_units"), records("leases", "leases"),
                recurring("recurring lease charges", "lease_recurring_charges"), files("lease documents", "lease_documents"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first property", "/property", "PROPERTY_SETUP"); }
}
