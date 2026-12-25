package za.co.handyflow.platform.warehousing.application.internal;

import java.math.BigDecimal;
import java.util.UUID;

/** Moving a pallet licence plate with its stock. Pure, no database. The whole move is refused if any one line cannot move. */
public final class WhsePlateMoveRules {
    private WhsePlateMoveRules() {}

    /** Null when the plate may be moved to the destination, otherwise what is wrong. */
    public static String problem(String plateStatus, int lineCount, UUID plateWarehouse, UUID currentLocation, UUID destLocation, UUID destWarehouse) {
        if (!"ISSUED".equals(plateStatus)) return "This plate has been voided.";
        if (lineCount == 0) return "There is no stock recorded on this plate, so there is nothing to move.";
        if (destLocation == null) return "Choose where the plate is going.";
        if (!plateWarehouse.equals(destWarehouse)) return "This plate was issued for a different warehouse than that location.";
        if (destLocation.equals(currentLocation)) return "The plate is already at that location.";
        return null;
    }

    /** What can be moved from a stock line: on hand less what is already allocated to orders. */
    public static BigDecimal movable(BigDecimal onHand, BigDecimal allocated) {
        BigDecimal m = onHand.subtract(allocated);
        return m.signum() < 0 ? BigDecimal.ZERO : m;
    }

    /** Null when the quantity on the plate can all be moved, otherwise a message naming the stock. */
    public static String shortage(String sku, BigDecimal qtyOnPlate, BigDecimal onHand, BigDecimal allocated) {
        BigDecimal free = movable(onHand, allocated);
        if (qtyOnPlate.compareTo(free) > 0) {
            return sku + ": the plate says " + qtyOnPlate.stripTrailingZeros().toPlainString() + " but only " + free.stripTrailingZeros().toPlainString()
                    + " is free to move (the rest is used or allocated). Nothing was moved; correct the plate first.";
        }
        return null;
    }
}
