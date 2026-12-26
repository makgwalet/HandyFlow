package za.co.handyflow.platform.billing.domain.model;

import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import za.co.handyflow.platform.shared.EntitlementChanges;

/** Clears the company's cached access whenever a Subscription or TenantModule is saved through JPA. SQL writers call EntitlementChanges themselves. */
public class EntitlementChangeListener {

    @PostPersist
    @PostUpdate
    @PostRemove
    void changed(Object row) {
        if (row instanceof Subscription s) EntitlementChanges.of(s.getTenantId().getValue());
        else if (row instanceof TenantModule m) EntitlementChanges.of(m.getTenantId());
    }
}
