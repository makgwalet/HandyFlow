package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** T3: the cart as the sale would price it. The till shows these numbers and does no VAT sums of its own. */
public record PriceCartResponse(
        List<Line> lines, BigDecimal subtotal, BigDecimal discount, BigDecimal vat, BigDecimal total, String vatLabel) {

    public record Line(UUID catalogueItemId, String itemName, BigDecimal qty, BigDecimal unitPrice, BigDecimal discountPct,
                       BigDecimal discountAmount, BigDecimal vatRate, BigDecimal vatAmount, BigDecimal lineTotal) {}
}
