package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.LookupProvider;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.UUID;

/** Ledger accounts to choose from. */
@Component
@RequiredArgsConstructor
class AccountLookup implements LookupProvider {

    private final ChartOfAccountsSeeder coaSeeder;

    @Override public String kind() { return "accounts"; }

    @Override public boolean mayRead(TenantId tenant, Set<String> held, UUID user) { return LookupProvider.any(held, "ACCOUNTING_READ"); }

    @Override public Lookup lookup(TenantId tenant, Set<String> held, UUID user) {
        coaSeeder.seedForTenant(tenant);   // as the list of accounts does: a new company gets the standard accounts at the first look
        return new Lookup(ListQuery.of("acc_accounts", tenant).search("r.account_code || ' ' || r.account_name").by("code", ListQuery.Key.text("r.account_code")),
                "r.account_code || ' ' || r.account_name", "r.account_type", "CASE WHEN r.active THEN 'ACTIVE' ELSE 'INACTIVE' END", "r.active");
    }
}
