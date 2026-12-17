package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * S1: items POS sold in the period whose catalogue entry has no item type. POS treats such an item as stock. Read-only;
 * the type is corrected in the catalogue, not here.
 */
public record UntypedItemsResponse(
        LocalDate from, LocalDate to, String timeZone,
        int itemsChecked, boolean itemsCapped, List<Line> items, List<String> notes) {

    /** {@code kind} is NO_TYPE (the catalogue holds no type) or NOT_FOUND (the catalogue no longer returns the item). */
    public record Line(UUID itemId, String name, String sku, String kind, BigDecimal qtySold, Instant lastSold) {}
}
