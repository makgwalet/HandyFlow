package za.co.handyflow.platform.collectionsagency.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class CollectionsAgencyModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    CollectionsAgencyModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "collectionsagency",
                records("clients", "collagency_clients"), records("debtor accounts", "collagency_debtor_accounts"), records("trust transactions", "collagency_trust_transactions"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first client", "/collections-agency", "COLLECTIONSAGENCY_MANAGE"); }
}
