package za.co.handyflow.platform.invoicing.domain.model;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The price a customer is charged for a catalogue item: the price on the customer's list where the list has one, otherwise
 * the item's normal selling price. A price list only holds prices that were set on it, so a missing price is not a free item.
 * Pure.
 */
public final class CustomerPriceRules {
    private CustomerPriceRules() {}

    public record Price(UUID itemId, BigDecimal price, boolean onList) {}

    /**
     * @param onList     prices found on the customer's list (may be empty or lack items)
     * @param standard   the normal selling price of each item
     */
    public static Map<UUID, Price> resolve(Iterable<UUID> itemIds, Map<UUID, BigDecimal> onList, Map<UUID, BigDecimal> standard) {
        Map<UUID, Price> out = new HashMap<>();
        for (UUID id : itemIds) {
            BigDecimal listed = onList == null ? null : onList.get(id);
            if (listed != null && listed.signum() >= 0) { out.put(id, new Price(id, listed, true)); continue; }
            BigDecimal normal = standard == null ? null : standard.get(id);
            if (normal != null) out.put(id, new Price(id, normal, false));
        }
        return out;
    }
}
