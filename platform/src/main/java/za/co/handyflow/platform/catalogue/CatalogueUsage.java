package za.co.handyflow.platform.catalogue;

import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Lets another module say where it still uses a catalogue item, so the item is not deleted from under it.
 * Each module that keeps item ids (quotes, recurring billing, stock) implements this; the catalogue asks all of them.
 */
public interface CatalogueUsage {

    /** Short descriptions of open uses of the item, for example "open quote Q-0012"; empty when it is not in use. At most a few are needed. */
    List<String> openUses(TenantId tenantId, UUID itemId);
}
