package za.co.handyflow.platform.fleet.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.LookupProvider;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.UUID;

/** Vehicles to choose from. A retired one cannot be chosen. */
@Component
class VehicleLookup implements LookupProvider {

    @Override public String kind() { return "vehicles"; }

    @Override public String module() { return "fleet"; }

    @Override public boolean mayRead(TenantId tenant, Set<String> held, UUID user) { return LookupProvider.any(held, "FLEET_READ"); }

    @Override public Lookup lookup(TenantId tenant, Set<String> held, UUID user) {
        return new Lookup(ListQuery.of("fleet_vehicles", tenant).and("r.deleted_at IS NULL").search("r.registration", "r.make || ' ' || r.model").by("registration", ListQuery.Key.text("r.registration")),
                "r.registration", "concat_ws(' ', r.make, r.model, r.year)", "r.status", "r.status <> 'RETIRED'");
    }
}
