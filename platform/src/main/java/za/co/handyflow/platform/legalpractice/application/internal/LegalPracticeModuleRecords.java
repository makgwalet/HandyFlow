package za.co.handyflow.platform.legalpractice.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class LegalPracticeModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    LegalPracticeModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "legalpractice",
                records("clients", "lp_clients"), records("matters", "lp_matters"), records("invoices", "lp_invoices"),
                files("documents", "lp_documents"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first client", "/legal-practice", "LEGALPRACTICE_MANAGE"); }
}
