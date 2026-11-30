package za.co.handyflow.platform.admin;

import java.util.Optional;
import java.util.UUID;

/** Read-only view of the tier a tenant has for a module (admin owns the tier book). Other modules use this, never the tables. */
public interface ModuleTierFacade {

    /** The tenant's current tier code for the module, for example "GROWTH"; empty when no tier has been assigned. */
    Optional<String> currentTier(UUID tenantId, String moduleKey);
}
