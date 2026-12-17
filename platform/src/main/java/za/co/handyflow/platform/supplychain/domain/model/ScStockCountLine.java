package za.co.handyflow.platform.supplychain.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * SC2. One counted item. Expected quantity and unit cost are snapshots taken when the line is opened and are never rewritten, so a later
 * cost change cannot change an old count. The decision about a line comes from StockCountRules; this class only records it.
 */
@Entity
@Table(name = "sc_stock_count_lines")
@Getter
@NoArgsConstructor
public class ScStockCountLine {

    @Id UUID id;
    @Column(name = "tenant_id",         nullable = false) UUID tenantId;
    @Column(name = "count_id",          nullable = false) UUID countId;
    @Column(name = "inventory_id",      nullable = false) UUID inventoryId;
    @Column(name = "catalogue_item_id", nullable = false) UUID catalogueItemId;
    @Column(name = "expected_qty", nullable = false, precision = 12, scale = 3, updatable = false) BigDecimal expectedQty;
    @Column(name = "counted_qty",  precision = 12, scale = 3) BigDecimal countedQty;
    @Column(name = "variance_qty", precision = 12, scale = 3) BigDecimal varianceQty;
    @Column(name = "valuation_basis", nullable = false, length = 12, updatable = false) String valuationBasis = "AVG_COST";
    @Column(name = "unit_cost",    precision = 15, scale = 2, updatable = false) BigDecimal unitCost;
    @Column(name = "variance_amount", precision = 15, scale = 2) BigDecimal varianceAmount;
    @Column(name = "reason_code", length = 20) String reasonCode;
    @Column(nullable = false, length = 22) String status = "COUNTED";
    @Column(name = "review_reasons", length = 200) String reviewReasons;
    @Column(name = "counted_by") UUID countedBy;
    @Column(name = "counted_at") Instant countedAt;
    @Column(name = "reviewed_by") UUID reviewedBy;
    @Column(name = "reviewed_by_name") String reviewedByName;
    @Column(name = "reviewed_at") Instant reviewedAt;
    @Column(name = "review_note", length = 500) String reviewNote;
    @Column(name = "movement_id") UUID movementId;

    /** Opens a line with the snapshot. Nothing is counted yet. */
    public static ScStockCountLine open(UUID tenantId, UUID countId, UUID inventoryId, UUID catalogueItemId, BigDecimal expectedQty, BigDecimal unitCost) {
        ScStockCountLine l = new ScStockCountLine();
        l.id = UUID.randomUUID();
        l.tenantId = tenantId; l.countId = countId; l.inventoryId = inventoryId; l.catalogueItemId = catalogueItemId;
        l.expectedQty = expectedQty; l.unitCost = unitCost;
        return l;
    }

    /** Records what was counted and what the rules made of it, while the count is a draft. A later count of the same line overwrites an earlier try. */
    public void record(BigDecimal counted, BigDecimal variance, BigDecimal amount, String reason, String decidedStatus, String reviewReasons, UUID by) {
        if (movementId != null) throw new IllegalStateException("This line has already been applied");
        this.countedQty = counted; this.varianceQty = variance; this.varianceAmount = amount; this.reasonCode = reason;
        this.status = decidedStatus; this.reviewReasons = reviewReasons;
        this.countedBy = by; this.countedAt = Instant.now();
    }

    /** Re-decides a counted line at submit with today's settings, without touching who counted it or when. */
    public void redecide(String decidedStatus, String reviewReasons) {
        if (movementId != null) throw new IllegalStateException("This line has already been applied");
        if (countedQty == null) throw new IllegalStateException("This line has not been counted");
        this.status = decidedStatus; this.reviewReasons = reviewReasons;
    }

    /** NEEDS_REVIEW to APPROVED. The adjustment is written by the service, which then calls {@link #applied}. */
    public void approve(UUID by, String byName, String note) {
        if (!"NEEDS_REVIEW".equals(status)) throw new IllegalStateException("Only a line waiting for review can be approved");
        this.status = "APPROVED"; this.reviewedBy = by; this.reviewedByName = byName; this.reviewedAt = Instant.now(); this.reviewNote = note;
    }

    /** NEEDS_REVIEW to REJECTED_INVESTIGATE. Stock is not changed, and a rejection needs its note. */
    public void reject(UUID by, String byName, String note) {
        if (!"NEEDS_REVIEW".equals(status)) throw new IllegalStateException("Only a line waiting for review can be rejected");
        if (note == null || note.isBlank()) throw new IllegalArgumentException("Say why the difference is rejected");
        this.status = "REJECTED_INVESTIGATE"; this.reviewedBy = by; this.reviewedByName = byName; this.reviewedAt = Instant.now(); this.reviewNote = note;
    }

    /** Stores the movement that applied this line. Once set it is never replaced, so a line cannot be applied twice. */
    public void applied(UUID movementId) {
        if (this.movementId != null) throw new IllegalStateException("This line has already been applied");
        if ("REJECTED_INVESTIGATE".equals(status)) throw new IllegalStateException("A rejected line is never applied");
        this.movementId = movementId;
    }
}
