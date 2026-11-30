package za.co.handyflow.platform.catalogue.domain.model;

import java.math.BigDecimal;

/**
 * Who may put a selling price on a new item or variant, and let it go live, when price changes need approval.
 * Without this, a person with only the write permission could set any price on a new item and it would sell at once.
 * Such a person saves the item with a price of 0.00 as a draft; someone who may change prices then sets the price
 * through a price change request.
 */
public final class NewPriceRules {
    private NewPriceRules() {}

    public static final String PRICE_MESSAGE =
            "Prices on this account need approval. Save the item with a price of 0.00; someone who may change prices then sets the price.";
    public static final String ACTIVATE_MESSAGE =
            "This item has no price yet. Someone who may change prices must set one before it goes live.";

    /** Whether this person's new items are held back as drafts with no real price. */
    public static boolean held(boolean approvalRequired, boolean canWritePrices) {
        return approvalRequired && !canWritePrices;
    }

    /** A new item: a held person may only enter a zero price. */
    public static void checkNewItem(boolean approvalRequired, boolean canWritePrices, BigDecimal price) {
        if (held(approvalRequired, canWritePrices) && price != null && price.signum() != 0) throw new IllegalArgumentException(PRICE_MESSAGE);
    }

    /** A new variant: a held person may only use the main item's own price, because a variant of a live item goes live too. */
    public static void checkNewVariant(boolean approvalRequired, boolean canWritePrices, BigDecimal rowPrice, BigDecimal parentPrice) {
        if (!held(approvalRequired, canWritePrices) || rowPrice == null) return;
        if (parentPrice != null && rowPrice.compareTo(parentPrice) == 0) return;
        throw new IllegalArgumentException(PRICE_MESSAGE);
    }

    /** Going live: a held person cannot activate an item whose price is still zero. */
    public static void checkActivation(boolean approvalRequired, boolean canWritePrices, BigDecimal price) {
        if (held(approvalRequired, canWritePrices) && (price == null || price.signum() == 0)) throw new IllegalArgumentException(ACTIVATE_MESSAGE);
    }
}
