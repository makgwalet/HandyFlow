package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Whether a catalogue item may go on a new quote or invoice line. Only an ACTIVE item may be sold, and the price
 * after any line discount may not be under the item's minimum price. The minimum is never put in the message.
 */
public final class CatalogueSaleRules {
    private CatalogueSaleRules() {}

    /**
     * @param foreign true for a foreign-currency line, where the price entered is not in rand and cannot be compared with the minimum
     * @return null when the line is fine, otherwise why not
     */
    public static String problem(String name, String status, BigDecimal minPrice, BigDecimal unitPrice, BigDecimal discountPercent, boolean foreign) {
        String label = name == null || name.isBlank() ? "This item" : "'" + name.trim() + "'";
        if (status != null && !"ACTIVE".equals(status)) {
            return label + " cannot be sold because it is " + status.toLowerCase(Locale.ROOT).replace('_', ' ') + ".";
        }
        if (foreign || minPrice == null || unitPrice == null) return null;
        BigDecimal off = discountPercent == null ? BigDecimal.ZERO : discountPercent;
        BigDecimal effective = unitPrice.multiply(BigDecimal.valueOf(100).subtract(off))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (effective.compareTo(minPrice) < 0) return "The price for " + label + " is below the lowest price allowed for it.";
        return null;
    }
}
