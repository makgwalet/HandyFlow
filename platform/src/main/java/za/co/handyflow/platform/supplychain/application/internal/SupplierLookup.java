package za.co.handyflow.platform.supplychain.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.LookupProvider;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.UUID;

/** Suppliers to choose from: only approved ones. */
@Component
class SupplierLookup implements LookupProvider {

    @Override public String kind() { return "suppliers"; }

    @Override public boolean mayRead(TenantId tenant, Set<String> held, UUID user) { return LookupProvider.any(held, "SCM_READ"); }

    @Override public Lookup lookup(TenantId tenant, Set<String> held, UUID user) {
        return new Lookup(ListQuery.of("sc_suppliers", tenant).and("r.deleted_at IS NULL").search("r.name", "r.registration_number", "r.contact_name").by("name", ListQuery.Key.text("r.name")),
                "r.name", "COALESCE(r.contact_name, r.city)", "r.status", "r.status = 'ACTIVE'");
    }
}
