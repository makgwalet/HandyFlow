package za.co.handyflow.platform.supplychain.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "sc_po_lines")
@Getter
@NoArgsConstructor
public class ScPoLine {

    @Id UUID id;
    @Column(name = "purchase_order_id", nullable = false) UUID purchaseOrderId;
    @Column(name = "tenant_id",         nullable = false) UUID tenantId;
    @Column(name = "catalogue_item_id") UUID catalogueItemId;
    @Column(name = "item_name",         nullable = false) String itemName;
    @Column(name = "supplier_sku")      String supplierSku;
    @Column(name = "qty_ordered",       nullable = false, precision = 12, scale = 3) BigDecimal qtyOrdered;
    /** Accepted quantity only — rejected goods never count as received against the PO. */
    @Column(name = "qty_received",      nullable = false, precision = 12, scale = 3) BigDecimal qtyReceived   = BigDecimal.ZERO;
    @Column(name = "qty_invoiced",      nullable = false, precision = 12, scale = 3) BigDecimal qtyInvoiced   = BigDecimal.ZERO;
    @Column(name = "unit_cost",         nullable = false, precision = 15, scale = 2) BigDecimal unitCost;
    // ScmService always resolves a concrete default via VatRateProvider before calling create();
    // this field default and the factory fallback are defensive backstops only.
    @Column(name = "vat_rate",          nullable = false, precision = 5,  scale = 2) BigDecimal vatRate       = BigDecimal.valueOf(15);
    @Column(name = "vat_amount",        nullable = false, precision = 15, scale = 2) BigDecimal vatAmount     = BigDecimal.ZERO;
    @Column(name = "line_total",        nullable = false, precision = 15, scale = 2) BigDecimal lineTotal     = BigDecimal.ZERO;
    @Column(name = "line_total_incl",   nullable = false, precision = 15, scale = 2) BigDecimal lineTotalIncl = BigDecimal.ZERO;
    @Column(name = "is_fully_received", nullable = false) boolean isFullyReceived = false;
    @Column(name = "expected_delivery") LocalDate expectedDelivery;
    String notes;

    public static ScPoLine create(UUID tenantId, UUID purchaseOrderId, UUID catalogueItemId,
                                  String itemName, String supplierSku,
                                  BigDecimal qtyOrdered, BigDecimal unitCost, BigDecimal vatRate) {
        ScPoLine l = new ScPoLine();
        l.id = UUID.randomUUID();
        l.tenantId = tenantId;
        l.purchaseOrderId = purchaseOrderId;
        l.catalogueItemId = catalogueItemId;
        l.itemName = itemName;
        l.supplierSku = supplierSku;
        l.qtyOrdered = qtyOrdered;
        l.unitCost = unitCost;
        l.vatRate = vatRate != null ? vatRate : BigDecimal.valueOf(15);
        l.recalculate();
        return l;
    }

    public void recordReceived(BigDecimal qty) {
        this.qtyReceived = this.qtyReceived.add(qty);
        this.isFullyReceived = this.qtyReceived.compareTo(this.qtyOrdered) >= 0;
    }

    /** NEW (chunk 2): undoes a receipt when a posted GR is reversed. Never goes below zero. */
    public void reverseReceived(BigDecimal qty) {
        this.qtyReceived = this.qtyReceived.subtract(qty).max(BigDecimal.ZERO);
        this.isFullyReceived = this.qtyReceived.compareTo(this.qtyOrdered) >= 0;
    }

    /**
     * NEW (chunk 3): applies an approved amendment. Null arguments leave that field as is.
     * Totals and the fully-received flag are recomputed. The service has already validated
     * that qty is not below what has been received.
     */
    public void amend(BigDecimal qty, BigDecimal newUnitCost, BigDecimal newVatRate) {
        if (qty != null) this.qtyOrdered = qty;
        if (newUnitCost != null) this.unitCost = newUnitCost;
        if (newVatRate != null) this.vatRate = newVatRate;
        recalculate();
        this.isFullyReceived = this.qtyReceived.compareTo(this.qtyOrdered) >= 0;
    }

    /** SC-1: the order is closed short, so what was received is all that was ever ordered. */
    public void shortClose() {
        this.qtyOrdered = this.qtyReceived;
        this.isFullyReceived = true;
        recalculate();
    }

    private void recalculate() {
        this.lineTotal     = qtyOrdered.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
        this.vatAmount     = lineTotal.multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        this.lineTotalIncl = lineTotal.add(vatAmount);
    }
}
