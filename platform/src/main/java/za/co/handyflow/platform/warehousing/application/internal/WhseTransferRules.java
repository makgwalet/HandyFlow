package za.co.handyflow.platform.warehousing.application.internal;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Transfer orders between two warehouses. Pure, no database. The service reads the facts (what the item is, where the location is) and asks here.
 * Only good (AVAILABLE) unallocated stock moves; serial-tracked items are refused for now; a lot-tracked item must name its lot.
 */
public final class WhseTransferRules {
    private WhseTransferRules() {}

    public static final int MAX_LINES = 200;
    public static final BigDecimal MAX_QTY = new BigDecimal("9999999");
    public static final String DRAFT = "DRAFT", IN_TRANSIT = "IN_TRANSIT", RECEIVED = "RECEIVED", CANCELLED = "CANCELLED";

    public record Line(UUID itemId, UUID lotId, UUID fromLocationId, BigDecimal qty) {}

    public static String numberFor(long next) { return "TRF" + String.format("%05d", next); }

    public static void checkHeader(UUID from, UUID to) {
        if (from == null || to == null) throw new IllegalArgumentException("Choose the warehouse the stock leaves and the one it goes to.");
        if (from.equals(to)) throw new IllegalArgumentException("The two warehouses must be different. To move stock within a warehouse, use a location transfer.");
    }

    /** Quantity: above zero, at most three decimals, and not absurd. */
    public static void checkQty(BigDecimal qty) {
        if (qty == null || qty.signum() <= 0) throw new IllegalArgumentException("The quantity must be above zero.");
        if (qty.stripTrailingZeros().scale() > 3) throw new IllegalArgumentException("The quantity can have at most three decimals.");
        if (qty.compareTo(MAX_QTY) > 0) throw new IllegalArgumentException("The quantity is too large.");
    }

    public static void checkLines(List<Line> lines) {
        if (lines == null || lines.isEmpty()) throw new IllegalArgumentException("Add at least one line.");
        if (lines.size() > MAX_LINES) throw new IllegalArgumentException("A transfer can have at most " + MAX_LINES + " lines.");
        Set<String> seen = new HashSet<>();
        for (Line l : lines) {
            if (l.itemId() == null || l.fromLocationId() == null) throw new IllegalArgumentException("Every line needs an item and a location to take it from.");
            checkQty(l.qty());
            if (!seen.add(l.itemId() + "|" + l.lotId() + "|" + l.fromLocationId())) {
                throw new IllegalArgumentException("The same item, lot and location is on two lines. Combine them into one.");
            }
        }
    }

    /** What the item needs: no serials, and a lot exactly when it is lot-tracked. */
    public static void checkItem(String sku, boolean lotTracked, boolean serialTracked, UUID lotId) {
        if (serialTracked) throw new IllegalArgumentException(sku + " is serial-tracked. Serial-tracked items cannot be moved on a transfer order yet.");
        if (lotTracked && lotId == null) throw new IllegalArgumentException(sku + " is lot-tracked. Choose the lot to send.");
        if (!lotTracked && lotId != null) throw new IllegalArgumentException(sku + " is not lot-tracked, so no lot can be chosen.");
    }

    public static void checkDispatch(String status) {
        if (!DRAFT.equals(status)) throw new IllegalStateException("Only a draft transfer can be dispatched. This one is " + word(status) + ".");
    }

    public static void checkCancel(String status) {
        if (!DRAFT.equals(status)) throw new IllegalStateException("Only a draft transfer can be cancelled. This one is " + word(status)
                + (IN_TRANSIT.equals(status) ? "; receive the stock or send it back instead." : "."));
    }

    public static BigDecimal remaining(BigDecimal sent, BigDecimal received, BigDecimal returned) {
        return sent.subtract(received).subtract(returned);
    }

    /** A receipt or a send-back: only while in transit, a valid quantity, and not more than is still on the way. */
    public static void checkMove(String status, BigDecimal qty, BigDecimal remaining) {
        if (!IN_TRANSIT.equals(status)) throw new IllegalStateException("Stock can only be received or sent back while the transfer is in transit. This one is " + word(status) + ".");
        checkQty(qty);
        if (qty.compareTo(remaining) > 0) throw new IllegalArgumentException("Only " + remaining.stripTrailingZeros().toPlainString() + " is still on its way for this line.");
    }

    /** Every line fully received or sent back. */
    public static boolean complete(List<BigDecimal> remainingPerLine) {
        return !remainingPerLine.isEmpty() && remainingPerLine.stream().allMatch(r -> r.signum() == 0);
    }

    private static String word(String status) { return status == null ? "unknown" : status.toLowerCase(java.util.Locale.ROOT).replace('_', ' '); }
}
