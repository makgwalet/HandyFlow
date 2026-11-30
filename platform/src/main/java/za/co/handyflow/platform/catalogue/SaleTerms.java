package za.co.handyflow.platform.catalogue;

import java.math.BigDecimal;

/**
 * What another module needs to know before it puts a catalogue item on a document: whether the item may be sold
 * and the lowest price allowed. The minimum price is never shown to a user; callers only compare against it.
 *
 * @param status the lifecycle state name (ACTIVE, SUSPENDED, DISCONTINUED, DRAFT, ARCHIVED)
 * @param minPrice the lowest allowed selling price, or null when none is set
 */
public record SaleTerms(String name, String status, BigDecimal minPrice) {}
