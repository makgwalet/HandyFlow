package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * T3: the one place a cart's totals are worked out. A sale and the read-only price-cart call both use it, so the till can show
 * the server's numbers instead of doing its own VAT sums. The arithmetic is the sale's own, moved here unchanged:
 * sale discount comes off the net after line discounts, and VAT is taken on each line after its share of that discount.
 */
final class PosPricingRules {

    private PosPricingRules() {}

    record Totals(BigDecimal subtotal, BigDecimal vat, BigDecimal discount, BigDecimal saleDiscount, BigDecimal total) {}

    static Totals totals(List<PosTransactionItem> items, BigDecimal saleDiscountPct) {
        BigDecimal subtotal = BigDecimal.ZERO, vat = BigDecimal.ZERO, discount = BigDecimal.ZERO;
        for (PosTransactionItem i : items) {
            subtotal = subtotal.add(i.getUnitPrice().multiply(i.getQty()));
            vat      = vat.add(i.getVatAmount());
            discount = discount.add(i.getDiscountAmount());
        }
        BigDecimal saleDiscount = BigDecimal.ZERO;
        if (saleDiscountPct != null && saleDiscountPct.compareTo(BigDecimal.ZERO) > 0) {
            saleDiscount = subtotal.subtract(discount).multiply(saleDiscountPct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }
        discount = discount.add(saleDiscount);
        BigDecimal total = items.stream().map(PosTransactionItem::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add).subtract(saleDiscount);
        if (saleDiscount.signum() > 0) {
            // Phase 1A-6 (F-07): share the sale discount across the lines by value and take VAT on what is left.
            List<BigDecimal> nets = items.stream().map(i -> i.getUnitPrice().multiply(i.getQty()).subtract(i.getDiscountAmount())).toList();
            List<BigDecimal> rates = items.stream().map(PosTransactionItem::getVatRate).toList();
            if (items.stream().anyMatch(PosTransactionItem::isPriceIncludesVat)) {
                // T2b: an inclusive line's share of the sale discount comes off its shelf price and its VAT is the tax part of what is left.
                List<Boolean> inclusive = items.stream().map(PosTransactionItem::isPriceIncludesVat).toList();
                PosRefundRules.Priced p = priceMixed(nets, rates, inclusive, saleDiscount);
                vat = p.vat();
                total = p.total();
            } else {
                PosRefundRules.Priced p = PosRefundRules.priceWithSaleDiscount(nets, rates, saleDiscount);
                vat = p.vat();
                total = p.total();
            }
        }
        if (items.stream().anyMatch(PosTransactionItem::isPriceIncludesVat)) {
            // T2b: with VAT inside the shelf price, "subtotal - discount + VAT = total" still has to read true on receipts and reports,
            // so the subtotal is the shelf total less the tax in the final amount (what the till shows as "excl. VAT" after discount).
            subtotal = subtotal.subtract(vat);
        }
        return new Totals(subtotal, vat, discount, saleDiscount, total);
    }

    /** Like the exclusive rule, but a line marked inclusive keeps its VAT inside what it costs. For lines of one kind only the first branch matters. */
    static PosRefundRules.Priced priceMixed(List<BigDecimal> values, List<BigDecimal> ratesPct, List<Boolean> inclusive, BigDecimal saleDiscount) {
        List<BigDecimal> shares = PosRefundRules.allocate(values, saleDiscount);
        BigDecimal vat = BigDecimal.ZERO, total = BigDecimal.ZERO;
        for (int i = 0; i < values.size(); i++) {
            BigDecimal after = values.get(i).subtract(shares.get(i)).max(BigDecimal.ZERO);
            if (Boolean.TRUE.equals(inclusive.get(i))) {
                PosInclusiveRules.Split s = PosInclusiveRules.split(after, ratesPct.get(i));
                vat = vat.add(s.vat());
                total = total.add(s.gross());
            } else {
                BigDecimal lineVat = after.multiply(ratesPct.get(i)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                vat = vat.add(lineVat);
                total = total.add(after).add(lineVat);
            }
        }
        return new PosRefundRules.Priced(vat, total);
    }

    /** "VAT (15%)" when every line carries the same rate, otherwise just "VAT". */
    static String vatLabel(List<BigDecimal> ratesPct) {
        if (ratesPct == null || ratesPct.isEmpty()) return "VAT";
        BigDecimal first = ratesPct.get(0);
        for (BigDecimal r : ratesPct) if (r == null || r.compareTo(first) != 0) return "VAT";
        return "VAT (" + first.stripTrailingZeros().toPlainString() + "%)";
    }

    /** What is wrong with a line the till asked to price, or null. Pricing never touches stock, so only the numbers are checked. */
    static String lineProblem(BigDecimal qty, BigDecimal unitPrice, BigDecimal discountPct) {
        if (qty == null || qty.signum() <= 0) return "Quantity must be more than zero.";
        if (unitPrice == null || unitPrice.signum() < 0) return "Price cannot be negative.";
        if (discountPct != null && (discountPct.signum() < 0 || discountPct.compareTo(BigDecimal.valueOf(100)) > 0)) return "Discount must be between 0 and 100%.";
        return null;
    }
}
