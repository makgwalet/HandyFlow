package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A credit note adjusts VAT at the rate the invoice was originally charged at, not at today's rate or the platform default.
 * An invoice with one rate gives that rate. An invoice with several gives the blended rate when none is asked for, and only a
 * rate that is on one of its lines when one is. Pure.
 */
public final class CreditNoteVatRules {
    private CreditNoteVatRules() {}

    /** A line of the invoice: its VAT rate and its amount excluding VAT. */
    public record Line(BigDecimal rate, BigDecimal amount) {}

    private static BigDecimal two(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    /** The rate for the credit note. Throws IllegalArgumentException when the rate asked for was never on the invoice. */
    public static BigDecimal rate(BigDecimal requested, BigDecimal invoiceSubtotal, BigDecimal invoiceVat, List<Line> lines) {
        Set<BigDecimal> distinct = new LinkedHashSet<>();
        for (Line l : lines) {
            if (l.amount() != null && l.amount().signum() != 0) distinct.add(two(l.rate() == null ? BigDecimal.ZERO : l.rate()));
        }
        BigDecimal blended = invoiceSubtotal == null || invoiceSubtotal.signum() <= 0 || invoiceVat == null ? two(BigDecimal.ZERO)
                : two(invoiceVat.multiply(BigDecimal.valueOf(100)).divide(invoiceSubtotal, 4, RoundingMode.HALF_UP));
        BigDecimal single = distinct.size() == 1 ? distinct.iterator().next() : null;
        if (requested == null) return single != null ? single : blended;
        BigDecimal asked = two(requested);
        if (distinct.contains(asked) || (single == null && asked.compareTo(blended) == 0)) return asked;
        throw new IllegalArgumentException("A credit note carries the VAT rate the invoice was issued at ("
                + (single != null ? single : blended).stripTrailingZeros().toPlainString() + "%), not " + asked.stripTrailingZeros().toPlainString() + "%");
    }
}
