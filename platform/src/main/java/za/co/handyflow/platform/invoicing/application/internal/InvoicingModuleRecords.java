package za.co.handyflow.platform.invoicing.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class InvoicingModuleRecords extends SqlModuleRecords {

    InvoicingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "invoicing",
                records("quotes", "quotes"), records("invoices", "invoices"), recurring("recurring invoices", "recurring_schedules").tenantIn("value"),
                files("attachments", "inv_attachment"));
    }
}
