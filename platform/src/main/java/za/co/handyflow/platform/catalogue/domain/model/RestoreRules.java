package za.co.handyflow.platform.catalogue.domain.model;

import java.time.Duration;
import java.time.Instant;

/** Pure rules for bringing a deleted item back. */
public final class RestoreRules {
    private RestoreRules() {}

    /** A variant deleted within this long of its parent went with it, and comes back with it. */
    public static final Duration TOGETHER = Duration.ofMinutes(1);

    public static boolean deletedTogether(Instant parentDeletedAt, Instant variantDeletedAt) {
        if (parentDeletedAt == null || variantDeletedAt == null) return false;
        return Duration.between(parentDeletedAt, variantDeletedAt).abs().compareTo(TOGETHER) <= 0;
    }

    /**
     * Why the item cannot come back, or null when it can. While it was deleted the name, SKU or barcode may have been given
     * to another item, and a variant needs a live main item.
     */
    public static String problem(String name, String sku, String barcode, boolean nameTaken, boolean skuTaken, boolean barcodeTaken,
                                 boolean isVariant, boolean parentLive) {
        if (isVariant && !parentLive) return "This is a variant of a deleted item. Restore the main item instead.";
        if (nameTaken) return "Another item is now called '" + name + "'. Rename that one first.";
        if (sku != null && skuTaken) return "Another item now uses the SKU '" + sku + "'.";
        if (barcode != null && barcodeTaken) return "Another item now uses the barcode '" + barcode + "'.";
        return null;
    }
}
