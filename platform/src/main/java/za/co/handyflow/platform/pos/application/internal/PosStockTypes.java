package za.co.handyflow.platform.pos.application.internal;

import java.util.Set;

/** Which catalogue item types are stock (design point S-2). One rule, used by selling and by the cut-over. */
final class PosStockTypes {

    private static final Set<String> STOCK = Set.of("PRODUCT", "CONSUMABLE");

    private PosStockTypes() {}

    /** PRODUCT and CONSUMABLE are stock; so is an item with no type (the catalogue's own default is PRODUCT). */
    static boolean isStock(String itemType) {
        return itemType == null || itemType.isBlank() || STOCK.contains(itemType.trim().toUpperCase());
    }
}
