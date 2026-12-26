package za.co.handyflow.platform.accounting.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class AccountingModuleRecords extends SqlModuleRecords {

    AccountingModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "accounting",
                records("journal entries", "acc_journal_entries"), records("bank transactions", "acc_bank_transactions"), recurring("recurring journals", "acc_recurring_journals"),
                files("journal attachments", "acc_journal_attachments"));
    }
}
