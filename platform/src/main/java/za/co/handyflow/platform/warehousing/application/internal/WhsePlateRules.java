package za.co.handyflow.platform.warehousing.application.internal;

import java.math.BigDecimal;
import java.util.UUID;

/** Pallet licence plate contents: what may be put on a plate. Pure, no database. */
public final class WhsePlateRules {
    private WhsePlateRules() {}

    public static final BigDecimal MAX_QTY = new BigDecimal("999999999");

    public static void checkQty(BigDecimal qty) {
        if (qty == null || qty.signum() <= 0) throw new IllegalArgumentException("The quantity must be more than zero.");
        if (qty.stripTrailingZeros().scale() > 3) throw new IllegalArgumentException("The quantity can have at most 3 decimals.");
        if (qty.compareTo(MAX_QTY) > 0) throw new IllegalArgumentException("The quantity is too large.");
    }

    /** What is on hand and not already on other plates. Never below zero. */
    public static BigDecimal free(BigDecimal onHand, BigDecimal onOtherPlates) {
        BigDecimal f = onHand.subtract(onOtherPlates);
        return f.signum() < 0 ? BigDecimal.ZERO : f;
    }

    public static void checkFits(BigDecimal qty, BigDecimal onHand, BigDecimal onOtherPlates) {
        BigDecimal free = free(onHand, onOtherPlates);
        if (qty.compareTo(free) > 0) throw new IllegalArgumentException("Only " + free.stripTrailingZeros().toPlainString() + " of this stock is on hand and not already on another plate.");
    }

    /** A plate holds stock from one location only. `plateLocation` is null while the plate is empty. */
    public static void checkSameLocation(UUID plateLocation, UUID lineLocation) {
        if (plateLocation != null && !plateLocation.equals(lineLocation)) throw new IllegalArgumentException("A plate can only hold stock from one location. Take its other stock off first.");
    }

    /** The plate's warehouse must be the warehouse the stock sits in. */
    public static void checkWarehouse(UUID plateWarehouse, UUID stockWarehouse) {
        if (!plateWarehouse.equals(stockWarehouse)) throw new IllegalArgumentException("This plate was issued for a different warehouse.");
    }

    /** More recorded on plates than is on hand (stock was used or moved since). */
    public static boolean isShort(BigDecimal onHand, BigDecimal onPlates) { return onPlates.compareTo(onHand) > 0; }

    public static void checkCanVoid(int lineCount) {
        if (lineCount > 0) throw new IllegalStateException("This plate still has stock recorded on it. Take the stock off first.");
    }
}
