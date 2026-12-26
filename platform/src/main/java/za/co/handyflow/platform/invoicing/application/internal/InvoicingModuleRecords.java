package za.co.handyflow.platform.invoicing.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class InvoicingModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    InvoicingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "invoicing",
                records("quotes", "quotes"), records("invoices", "invoices"), recurring("recurring invoices", "recurring_schedules").tenantIn("value"),
                files("attachments", "inv_attachment"));
    }

    @Override
    public Task firstTask() { return new Task("Create your first invoice", "/invoices/new", "INVOICE_CREATE"); }
}
