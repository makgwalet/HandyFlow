package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Line discounts: a percentage off quantity x unit price. Pure. */
public final class DiscountRules {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private DiscountRules() {}

    /** Null (no discount) counts as zero. */
    public static BigDecimal normalise(BigDecimal d) {
        return d == null ? BigDecimal.ZERO.setScale(2) : d.setScale(2, RoundingMode.HALF_UP);
    }

    public static String problem(BigDecimal d) {
        if (d == null) return null;
        if (d.signum() < 0 || d.compareTo(HUNDRED) > 0) return "A discount must be between 0% and 100%";
        return null;
    }

    /** Quantity x unit price less the discount, to the cent. */
    public static BigDecimal lineTotal(BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPercent) {
        BigDecimal gross = quantity.multiply(unitPrice);
        BigDecimal d = normalise(discountPercent);
        BigDecimal net = gross.multiply(HUNDRED.subtract(d)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return net.setScale(2, RoundingMode.HALF_UP);
    }

    /** What the discount took off, to the cent. */
    public static BigDecimal amount(BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPercent) {
        return quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP).subtract(lineTotal(quantity, unitPrice, discountPercent));
    }

    /** "Discount 10%" for a document line, or null when there is none. */
    public static String label(BigDecimal d) {
        if (d == null || d.signum() <= 0) return null;
        return "Discount " + d.stripTrailingZeros().toPlainString() + "%";
    }
}
