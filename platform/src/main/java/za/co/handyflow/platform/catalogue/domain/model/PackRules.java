package za.co.handyflow.platform.catalogue.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Pure rules for pack sizes: "Box of 12" is 12 of the item's own unit. */
public final class PackRules {
    private PackRules() {}

    public static final int MAX_PACKS = 5, MAX_NAME = 40;
    public static final BigDecimal MAX_QUANTITY = new BigDecimal("1000000");

    public static String name(String raw) {
        String n = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (n.isEmpty()) throw new IllegalArgumentException("Give the pack a name, for example Box or Case of 12.");
        if (n.length() > MAX_NAME) throw new IllegalArgumentException("A pack name can be at most " + MAX_NAME + " characters.");
        return n;
    }

    /** How many of the item's own unit are in the pack: more than 0, at most 1,000,000, up to 3 decimals. */
    public static BigDecimal quantity(BigDecimal q) {
        if (q == null || q.signum() <= 0) throw new IllegalArgumentException("The quantity in a pack must be more than 0.");
        if (q.compareTo(MAX_QUANTITY) > 0) throw new IllegalArgumentException("The quantity in a pack is too large.");
        if (q.stripTrailingZeros().scale() > 3) throw new IllegalArgumentException("The quantity in a pack can have at most 3 decimals.");
        return q.setScale(3, RoundingMode.UNNECESSARY);
    }

    /** What one pack sells for: its own price when set, otherwise the unit price times the quantity. */
    public static BigDecimal packPrice(BigDecimal unitPrice, BigDecimal quantity, BigDecimal packOverride) {
        if (packOverride != null) return packOverride.setScale(2, RoundingMode.HALF_UP);
        if (unitPrice == null) return null;
        return unitPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
    }

    /** Own units in a number of packs: 3 boxes of 12 is 36. */
    public static BigDecimal units(BigDecimal packs, BigDecimal quantityPerPack) {
        return packs.multiply(quantityPerPack).stripTrailingZeros();
    }

    /** What one own unit costs when bought by the pack: the pack's cost spread over its quantity, to 4 decimals. */
    public static BigDecimal unitCost(BigDecimal packCost, BigDecimal quantityPerPack) {
        return packCost.divide(quantityPerPack, 4, RoundingMode.HALF_UP);
    }
}
