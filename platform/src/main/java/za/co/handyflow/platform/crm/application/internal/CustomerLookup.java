package za.co.handyflow.platform.crm.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.LookupProvider;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.UUID;

/** Customers to choose from. A blocked or inactive one cannot be chosen, and is still shown where it was chosen before. */
@Component
class CustomerLookup implements LookupProvider {

    @Override public String kind() { return "customers"; }

    @Override public boolean mayRead(TenantId tenant, Set<String> held, UUID user) { return LookupProvider.any(held, "CUSTOMER_READ"); }

    @Override public Lookup lookup(TenantId tenant, Set<String> held, UUID user) {
        return new Lookup(ListQuery.of("customers", tenant).and("r.deleted_at IS NULL").search("r.name", "r.email", "r.phone").by("name", ListQuery.Key.text("r.name")),
                "r.name", "COALESCE(r.email, r.phone)", "r.status", "r.status = 'ACTIVE'");
    }
}
