package za.co.handyflow.platform.bookkeeping.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class BookkeepingModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    BookkeepingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "bookkeeping",
                records("clients", "bk_clients"), records("journal entries", "bk_journal_entries"), records("bank transactions", "bk_bank_transactions"),
                records("invoices", "bk_invoices"), files("query files", "bk_client_query_files"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first client", "/bookkeeping", "BOOKKEEPING_MANAGE"); }
}
