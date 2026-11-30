package za.co.handyflow.platform.catalogue;

import java.math.BigDecimal;
import java.util.UUID;

/** A pack size of an item for other modules: {@code quantity} is how many of the item's own unit it holds. */
public record PackInfo(UUID id, String name, BigDecimal quantity, BigDecimal price) {}
