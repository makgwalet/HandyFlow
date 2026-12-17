package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

// ── PosTransactionItem ────────────────────────────────────────────────────────
@Entity
@Table(name = "pos_transaction_items")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosTransactionItem {

    @Id private UUID id = UUID.randomUUID();

    @Column(name = "transaction_id",   nullable = false) private UUID       transactionId;
    @Column(name = "tenant_id",        nullable = false) private UUID       tenantId;
    @Column(name = "catalogue_item_id")                  private UUID       catalogueItemId;
    @Column(name = "item_name",        nullable = false) private String     itemName;
    private String     sku;
    @Column(nullable = false, precision = 12, scale = 3) private BigDecimal qty;
    @Column(name = "unit_price",    nullable = false, precision = 15, scale = 2) private BigDecimal unitPrice;
    @Column(name = "vat_rate",      nullable = false, precision = 5,  scale = 2) private BigDecimal vatRate      = BigDecimal.valueOf(15);
    @Column(name = "vat_amount",    nullable = false, precision = 15, scale = 2) private BigDecimal vatAmount    = BigDecimal.ZERO;
    @Column(name = "discount_pct",  nullable = false, precision = 5,  scale = 2) private BigDecimal discountPct  = BigDecimal.ZERO;
    @Column(name = "discount_amount",nullable = false, precision = 15, scale = 2) private BigDecimal discountAmount = BigDecimal.ZERO;
    @Column(name = "line_total",    nullable = false, precision = 15, scale = 2) private BigDecimal lineTotal;

    /** Refund lines only (phase 1A-6): the original sale line this line returns. Null on sale lines and on refunds made before V1321. */
    @Column(name = "original_item_id") private UUID originalItemId;

    /** Phase 2E. What one unit cost when it was sold. Null when unknown (sold before this, or no usable cost); never guessed. */
    @Column(name = "unit_cost", precision = 15, scale = 4) private BigDecimal unitCost;

    /**
     * T2b. True when {@code unitPrice} is the VAT-inclusive shelf price the customer saw, so {@code lineTotal} is that price times
     * quantity less discount, and {@code vatAmount} is the tax part of it. False on every line sold before inclusive pricing existed.
     */
    @Column(name = "price_includes_vat", nullable = false) private boolean priceIncludesVat = false;

    /** T6. STANDARD, ZERO_RATED or EXEMPT: the class the line was sold under. Null on lines sold before this existed. */
    @Column(name = "tax_class", length = 12) private String taxClass;

    public void recordTaxClass(String taxClass) { this.taxClass = taxClass; }

    public void recordCost(BigDecimal unitCost) { this.unitCost = unitCost; }

    /** Phase 2D. Refund lines only: RESELLABLE (back on the shelf) or DAMAGED (written off). Null elsewhere and on older refunds. */
    @Column(name = "disposition", length = 12) private String disposition;

    public void recordDisposition(String disposition) { this.disposition = disposition; }

    public void linkToOriginal(UUID originalItemId) { this.originalItemId = originalItemId; }

    public static PosTransactionItem create(UUID transactionId, UUID tenantId,
                                             UUID catalogueItemId, String itemName, String sku,
                                             BigDecimal qty, BigDecimal unitPrice,
                                             BigDecimal vatRate, BigDecimal discountPct) {
        PosTransactionItem i = new PosTransactionItem();
        i.transactionId    = transactionId;
        i.tenantId         = tenantId;
        i.catalogueItemId  = catalogueItemId;
        i.itemName         = itemName;
        i.sku              = sku;
        i.qty              = qty;
        i.unitPrice        = unitPrice;
        // FIX (VAT consolidation pass): both real callers in PosService
        // (processSale() via resolveVatRate(), and the refund path via
        // orig.getVatRate()) always resolve a concrete non-null vatRate
        // before reaching here — confirmed by reading both call sites —
        // so this fallback is not reachable through the real
        // application flow. Left as a defensive default rather than
        // wired to VatRateProvider directly: a domain entity's static
        // factory shouldn't reach into Spring-managed config, matching
        // the same convention already established for CatalogueItem's
        // own equivalent fallback.
        i.vatRate          = vatRate != null ? vatRate : BigDecimal.valueOf(15);
        i.discountPct      = discountPct != null ? discountPct : BigDecimal.ZERO;
        // Calculate line total
        BigDecimal lineSubtotal = unitPrice.multiply(qty);
        i.discountAmount   = lineSubtotal.multiply(i.discountPct)
                .divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
        BigDecimal afterDiscount = lineSubtotal.subtract(i.discountAmount);
        i.vatAmount        = afterDiscount.multiply(i.vatRate)
                .divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
        i.lineTotal        = afterDiscount.add(i.vatAmount);
        return i;
    }

    /**
     * T2b. A line whose amounts were worked out elsewhere from a VAT-inclusive price (a refund taking back the sold line's stored
     * amounts). Nothing is recomputed here, so the line carries exactly what it is given.
     */
    public static PosTransactionItem createInclusive(UUID transactionId, UUID tenantId,
                                                     UUID catalogueItemId, String itemName, String sku,
                                                     BigDecimal qty, BigDecimal unitPriceInclusive,
                                                     BigDecimal vatRate, BigDecimal discountPct,
                                                     BigDecimal discountAmount, BigDecimal vatAmount, BigDecimal lineTotal) {
        PosTransactionItem i = new PosTransactionItem();
        i.transactionId    = transactionId;
        i.tenantId         = tenantId;
        i.catalogueItemId  = catalogueItemId;
        i.itemName         = itemName;
        i.sku              = sku;
        i.qty              = qty;
        i.unitPrice        = unitPriceInclusive;
        i.vatRate          = vatRate;
        i.discountPct      = discountPct != null ? discountPct : BigDecimal.ZERO;
        i.discountAmount   = discountAmount;
        i.vatAmount        = vatAmount;
        i.lineTotal        = lineTotal;
        i.priceIncludesVat = true;
        return i;
    }
}
