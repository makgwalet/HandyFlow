package za.co.handyflow.platform.warehousing.application.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Adds up the history of one lot for a recall trace. Pure: no database. */
public final class WhseLotTraceRules {

    private WhseLotTraceRules() {}

    /** One stock movement of the lot. {@code qtyChange} is positive for stock in and negative for stock out. */
    public record Movement(Instant at, String type, BigDecimal qtyChange, String status, String referenceType, UUID referenceId, String referenceNumber,
                           UUID locationId, String locationCode, UUID recordedBy) {}

    /** Where the lot sits now. */
    public record Position(UUID inventoryId, UUID locationId, String locationCode, String status, BigDecimal qtyOnHand, BigDecimal qtyAllocated) {}

    public record Summary(BigDecimal received, BigDecimal returnedIn, BigDecimal shipped, BigDecimal otherNet, BigDecimal onHandNow, BigDecimal allocatedNow,
                          boolean ledgerBalances) {}

    /**
     * Received = receipts; returned in = returns from customers; shipped = what left on picks (shown as a positive number);
     * other = every other movement netted (adjustments, damage, loss, found, count variances, moves). {@code ledgerBalances}
     * is true when all movements net to what is on hand now, which is how the stock ledger is meant to reconcile.
     */
    public static Summary summarise(List<Movement> movements, List<Position> positions) {
        BigDecimal received = BigDecimal.ZERO, returned = BigDecimal.ZERO, shipped = BigDecimal.ZERO, other = BigDecimal.ZERO, net = BigDecimal.ZERO;
        for (Movement m : movements) {
            BigDecimal q = m.qtyChange() == null ? BigDecimal.ZERO : m.qtyChange();
            net = net.add(q);
            switch (m.type() == null ? "" : m.type()) {
                case "RECEIPT" -> received = received.add(q);
                case "RETURN" -> returned = returned.add(q);
                case "PICK", "SHIP" -> shipped = shipped.add(q.negate());
                default -> other = other.add(q);
            }
        }
        BigDecimal onHand = BigDecimal.ZERO, allocated = BigDecimal.ZERO;
        for (Position p : positions) {
            onHand = onHand.add(p.qtyOnHand() == null ? BigDecimal.ZERO : p.qtyOnHand());
            allocated = allocated.add(p.qtyAllocated() == null ? BigDecimal.ZERO : p.qtyAllocated());
        }
        return new Summary(received, returned, shipped, other, onHand, allocated, net.compareTo(onHand) == 0);
    }
}
