package za.co.handyflow.platform.catalogue.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** {@code price} is what one pack sells for (its own, or unit price times quantity); null when the item has no price. {@code ownPrice} says which. */
public record ItemPackResponse(UUID id, String name, BigDecimal quantity, BigDecimal price, boolean ownPrice) {}
