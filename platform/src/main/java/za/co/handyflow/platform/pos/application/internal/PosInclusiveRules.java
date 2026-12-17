package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * T2 groundwork (not yet used by the sale path): arithmetic for VAT-inclusive shelf prices. Pure.
 * The customer pays exactly the shelf price; VAT is the part of it that is tax. Every split satisfies net + vat = gross to the cent,
 * so no rounding cent is created or lost. A refund of the whole line returns exactly what was charged.
 * Nothing here is a tax opinion.
 */
final class PosInclusiveRules {

    private PosInclusiveRules() {}

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    record Split(BigDecimal net, BigDecimal vat, BigDecimal gross) {}

    /** Splits a VAT-inclusive amount. Net is worked out and rounded; VAT is the rest, so the two always add to the amount. */
    static Split split(BigDecimal gross, BigDecimal ratePct) {
        BigDecimal g = gross.setScale(2, RoundingMode.HALF_UP);
        BigDecimal rate = ratePct == null ? BigDecimal.ZERO : ratePct;
        BigDecimal net = g.multiply(HUNDRED).divide(HUNDRED.add(rate), 2, RoundingMode.HALF_UP);
        return new Split(net, g.subtract(net), g);
    }

    record Line(BigDecimal discountAmount, BigDecimal gross, BigDecimal net, BigDecimal vat) {}

    /** One line priced from its shelf (inclusive) unit price: the discount comes off the gross, then the rest is split. */
    static Line line(BigDecimal unitGross, BigDecimal qty, BigDecimal discountPct, BigDecimal ratePct) {
        BigDecimal base = unitGross.multiply(qty);
        BigDecimal pct = discountPct == null ? BigDecimal.ZERO : discountPct;
        BigDecimal discount = base.multiply(pct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        Split s = split(base.subtract(discount), ratePct);
        return new Line(discount, s.gross(), s.net(), s.vat());
    }

    record Priced(BigDecimal vat, BigDecimal total) {}

    /**
     * A sale discount taken off inclusive lines: shared across the lines by value (the last line takes the rounding rest), and
     * each line's VAT is the tax part of what it still costs.
     */
    static Priced priceWithSaleDiscount(List<BigDecimal> lineGrosses, List<BigDecimal> ratesPct, BigDecimal saleDiscount) {
        List<BigDecimal> shares = PosRefundRules.allocate(lineGrosses, saleDiscount);
        BigDecimal vat = BigDecimal.ZERO, total = BigDecimal.ZERO;
        for (int i = 0; i < lineGrosses.size(); i++) {
            BigDecimal after = lineGrosses.get(i).subtract(shares.get(i)).max(BigDecimal.ZERO);
            Split s = split(after, ratesPct.get(i));
            vat = vat.add(s.vat());
            total = total.add(s.gross());
        }
        return new Priced(vat, total);
    }

    /** A refund line's amounts: what goes back (gross), its VAT, and the part of the sold discount that goes with it. */
    record RefundLine(BigDecimal gross, BigDecimal vat, BigDecimal discount) {}

    /**
     * The refund of part of a line that earlier parts have already been refunded. The part that completes the quantity takes exactly
     * what is left of the charged gross and VAT, so the parts always add up to the amount charged, never a cent more or less.
     */
    static RefundLine refundLineAfterEarlier(BigDecimal soldGross, BigDecimal soldVat, BigDecimal soldDiscount, BigDecimal soldQty,
                                             BigDecimal qtyReturned, BigDecimal earlierQty, BigDecimal earlierGross, BigDecimal earlierVat) {
        RefundLine plain = refundLine(soldGross, soldVat, soldDiscount, soldQty, qtyReturned);
        if (earlierQty == null || earlierQty.signum() <= 0) return plain;
        if (earlierQty.add(qtyReturned).compareTo(soldQty) < 0) return plain;
        BigDecimal gross = soldGross.subtract(earlierGross == null ? BigDecimal.ZERO : earlierGross).max(BigDecimal.ZERO);
        BigDecimal vat = soldVat.subtract(earlierVat == null ? BigDecimal.ZERO : earlierVat).max(BigDecimal.ZERO).min(gross);
        return new RefundLine(gross, vat, plain.discount());
    }

    /** As {@link #refund}, plus the sold line's discount in proportion. A whole-line return takes the whole discount. */
    static RefundLine refundLine(BigDecimal soldGross, BigDecimal soldVat, BigDecimal soldDiscount, BigDecimal soldQty, BigDecimal qtyReturned) {
        Split s = refund(soldGross, soldVat, soldQty, qtyReturned);
        BigDecimal disc = soldDiscount == null ? BigDecimal.ZERO : soldDiscount;
        BigDecimal d = soldQty.signum() <= 0 || qtyReturned.signum() <= 0 ? BigDecimal.ZERO
                : qtyReturned.compareTo(soldQty) >= 0 ? disc : disc.multiply(qtyReturned).divide(soldQty, 2, RoundingMode.HALF_UP);
        return new RefundLine(s.gross(), s.vat(), d);
    }

    /**
     * What a refund of {@code qtyReturned} of an inclusive line gives back, taken from the amounts stored on the sold line, never
     * recomputed from a unit price: returning the whole quantity returns exactly the gross and VAT charged.
     */
    static Split refund(BigDecimal soldGross, BigDecimal soldVat, BigDecimal soldQty, BigDecimal qtyReturned) {
        if (soldQty.signum() <= 0 || qtyReturned.signum() <= 0) return new Split(BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2));
        if (qtyReturned.compareTo(soldQty) >= 0) return new Split(soldGross.subtract(soldVat), soldVat, soldGross);
        BigDecimal gross = soldGross.multiply(qtyReturned).divide(soldQty, 2, RoundingMode.HALF_UP);
        BigDecimal vat = soldVat.multiply(qtyReturned).divide(soldQty, 2, RoundingMode.HALF_UP);
        return new Split(gross.subtract(vat), vat, gross);
    }
}
