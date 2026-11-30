package za.co.handyflow.platform.invoicing.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

@Entity
@Table(name = "quote_line_items")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class QuoteLineItem {

    @Id
    private UUID id = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "quote_id", nullable = false)
    private Quote quote;

    @Embedded
    @AttributeOverride(name = "value",
            column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "catalogue_item_id")
    private UUID catalogueItemId;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false)
    private String unit;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 15, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal vatRate;

    @Column(name = "line_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal lineTotal;

    @Column(name = "vat_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "sort_order")
    private Integer sortOrder = 0;

    @Column(name = "discount_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal discountPercent = BigDecimal.ZERO;

    /** The unit price in the document's foreign currency, when it has one; the stored prices and totals are rand. */
    @Column(name = "foreign_unit_price", precision = 15, scale = 2)
    private BigDecimal foreignUnitPrice;

    /** Without a discount. */
    public static QuoteLineItem create(Quote quote, TenantId tenantId,
                                       UUID catalogueItemId,
                                       String description, String unit,
                                       BigDecimal quantity,
                                       BigDecimal unitPrice,
                                       BigDecimal vatRate,
                                       int sortOrder) {
        return create(quote, tenantId, catalogueItemId, description, unit, quantity, unitPrice, vatRate, sortOrder, BigDecimal.ZERO);
    }

    /** With a percentage discount off quantity x unit price; VAT is worked out on the discounted total. */
    public static QuoteLineItem create(Quote quote, TenantId tenantId,
                                       UUID catalogueItemId,
                                       String description, String unit,
                                       BigDecimal quantity,
                                       BigDecimal unitPrice,
                                       BigDecimal vatRate,
                                       int sortOrder, BigDecimal discountPercent) {
        QuoteLineItem item = new QuoteLineItem();
        item.quote = quote;
        item.tenantId = tenantId;
        item.catalogueItemId = catalogueItemId;
        item.description = description;
        item.unit = unit;
        item.quantity = quantity;
        item.unitPrice = unitPrice;
        item.vatRate = vatRate;
        item.sortOrder = sortOrder;
        item.discountPercent = za.co.handyflow.platform.invoicing.application.internal.DiscountRules.normalise(discountPercent);
        item.lineTotal = za.co.handyflow.platform.invoicing.application.internal.DiscountRules.lineTotal(quantity, unitPrice, discountPercent);
        item.vatAmount = item.lineTotal
                .multiply(vatRate.divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP))
                .setScale(2, RoundingMode.HALF_UP);
        return item;
    }

    /**
     * A line priced in a foreign currency: {@code foreignUnitPrice} is in that currency. The stored line total (rand) is the foreign line total
     * converted once at the rate, so it matches what the document shows. The stored unit price is the converted price, for display only.
     */
    public static QuoteLineItem createForeign(Quote quote, TenantId tenantId, UUID catalogueItemId, String description, String unit,
                                        BigDecimal quantity, BigDecimal foreignUnitPrice, BigDecimal vatRate, int sortOrder,
                                        BigDecimal discountPercent, BigDecimal rate) {
        QuoteLineItem item = create(quote, tenantId, catalogueItemId, description, unit, quantity,
                za.co.handyflow.platform.invoicing.application.internal.CurrencyRules.toBase(foreignUnitPrice, rate), vatRate, sortOrder, discountPercent);
        item.foreignUnitPrice = foreignUnitPrice;
        item.lineTotal = za.co.handyflow.platform.invoicing.application.internal.CurrencyRules.baseLine(quantity, foreignUnitPrice, discountPercent, rate);
        item.vatAmount = item.lineTotal
                .multiply(vatRate.divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP))
                .setScale(2, RoundingMode.HALF_UP);
        return item;
    }
}
