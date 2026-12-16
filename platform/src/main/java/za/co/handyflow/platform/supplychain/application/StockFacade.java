package za.co.handyflow.platform.supplychain.application;

import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What the Point of Sale needs from Supply Chain stock (POS stock design, 1B-1b). Quantities live only in
 * {@code sc_inventory}; every change is an immutable {@code sc_stock_movements} row. Callers never see
 * Supply Chain's entities or repositories.
 * <p>
 * Every method runs in the caller's transaction. Selling and returning are <b>idempotent by reference</b>:
 * repeating a call for the same sale or return writes nothing more, and a unique index backs this up.
 * "Available" for a sale is quantity on hand; quantity reserved against open purchase orders is a different
 * thing and is not subtracted.
 * <p>
 * The facade does not know which catalogue items are services. A caller must leave non-stock items out of
 * the lines it passes, otherwise they are treated as stock with none on hand.
 */
public interface StockFacade {

    /** A requested quantity of one catalogue item. Quantity must be above zero. */
    record Line(UUID catalogueItemId, BigDecimal qty) {}

    record Availability(UUID catalogueItemId, BigDecimal onHand, BigDecimal avgCost) {}

    /** What a sale took out, with the unit cost it was taken at (weighted average at the time). */
    record Issued(UUID catalogueItemId, BigDecimal qty, BigDecimal unitCost) {}

    record Shortage(UUID catalogueItemId, BigDecimal available, BigDecimal requested) {}

    /** What a returned quantity is linked to; decides the movement reference and so the idempotency key. */
    enum ReturnKind {
        REFUND("POS_REFUND"), VOID("POS_VOID");
        private final String referenceType;
        ReturnKind(String referenceType) { this.referenceType = referenceType; }
        public String referenceType() { return referenceType; }
    }

    /** One item's opening balance when a tenant moves its stock into Supply Chain. Reorder values of zero are left alone. */
    record OpeningLine(UUID catalogueItemId, BigDecimal qty, BigDecimal unitCost, BigDecimal reorderLevel, BigDecimal reorderQty) {}

    /**
     * @param applied     lines written as opening balances
     * @param alreadyDone lines that had already been opened by an earlier call (nothing written)
     * @param conflicts   items whose Supply Chain row already holds stock, so nothing was written for them and a person must decide
     */
    record OpeningResult(int applied, int alreadyDone, List<UUID> conflicts) {}

    /** RESELLABLE goes back on the shelf; DAMAGED is received and written off in the same step. */
    enum Disposition { RESELLABLE, DAMAGED }

    /**
     * The location tills sell from: the tenant's default store location, else its oldest active STORE location,
     * else a new one named "Main store" (created once, safely under concurrency).
     */
    UUID storeLocation(TenantId tenantId);

    /** One stock record at a location, for POS's stock screens. */
    record StockRow(UUID inventoryId, UUID catalogueItemId, BigDecimal onHand, BigDecimal avgCost,
                    BigDecimal reorderPoint, BigDecimal reorderQty, String binLocation, Instant updatedAt) {
        /** Low when a reorder point is set and on hand has reached it (the same rule Supply Chain uses). */
        public boolean isLow() { return reorderPoint.signum() > 0 && onHand.compareTo(reorderPoint) <= 0; }
    }

    /** One line of an item's movement history. */
    record MovementRow(UUID id, String movementType, BigDecimal qtyChange, BigDecimal qtyBefore, BigDecimal qtyAfter,
                       BigDecimal unitCost, String referenceType, UUID referenceId, String referenceNumber,
                       String notes, UUID createdBy, Instant createdAt) {}

    /** Every stock record at the location. Read only. */
    List<StockRow> stockAt(TenantId tenantId, UUID locationId);

    /** One item's stock record at the location, if it has one. Read only. */
    Optional<StockRow> stockOf(TenantId tenantId, UUID locationId, UUID catalogueItemId);

    /** The newest movements (at most {@code max}) of a stock record; empty if the record is not this tenant's. */
    Optional<List<MovementRow>> movements(TenantId tenantId, UUID inventoryId, int max);

    /** The store location tills sell from if one already exists. Read only: never creates one. */
    Optional<UUID> existingStoreLocation(TenantId tenantId);

    /** True once any POS sale, refund or void has moved stock in Supply Chain for this tenant. */
    boolean hasPosMovements(TenantId tenantId);

    /**
     * Writes one {@code OPENING} movement per line at the location, costed at the line's unit cost. Idempotent per item:
     * an item opened before is skipped. An item whose Supply Chain row already holds stock (and was not opened by this
     * call before) is reported as a conflict and left untouched; stock is never added on top of existing stock.
     */
    OpeningResult openBalances(TenantId tenantId, UUID locationId, List<OpeningLine> lines, UUID userId, String userName);

    /** On hand and average cost for each item at the location. Items with no inventory row are absent. */
    Map<UUID, Availability> availability(TenantId tenantId, UUID locationId, Collection<UUID> catalogueItemIds);

    /**
     * Takes the lines out for a sale. All lines are checked before anything is written; if any is short and
     * {@code allowNegative} is false, nothing changes and {@link InsufficientStockException} lists every shortage.
     * Lines for the same item are added together. Replaying the same {@code saleId} returns the earlier result.
     */
    List<Issued> issueForSale(TenantId tenantId, UUID locationId, UUID saleId, String saleNumber,
                              List<Line> lines, boolean allowNegative, UUID userId, String userName);

    /**
     * Puts returned quantities back, costed at what the original sale took them out at (current average cost when
     * the original sale is unknown). Replaying the same {@code returnId} writes nothing more.
     */
    void returnToStock(TenantId tenantId, UUID locationId, ReturnKind kind, UUID returnId, String returnNumber,
                       UUID saleId, List<Line> lines, Disposition disposition, UUID userId, String userName);
}
