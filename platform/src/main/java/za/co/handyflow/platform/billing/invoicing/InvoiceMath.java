package za.co.handyflow.platform.billing.invoicing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** The arithmetic of an invoice, in one place. Every line is rounded to cents, half up; VAT is worked out once, on the invoice total. */
public final class InvoiceMath {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public record Totals(BigDecimal exVat, BigDecimal vat, BigDecimal incVat) {}

    private InvoiceMath() {}

    public static BigDecimal cents(BigDecimal amount) { return amount.setScale(2, RoundingMode.HALF_UP); }

    /** A base price plus a price for each unit above the included number. Any of the unit figures may be missing. */
    public static BigDecimal price(BigDecimal base, BigDecimal perUnit, Integer included, Integer quantity) {
        BigDecimal b = base == null ? BigDecimal.ZERO : base;
        if (perUnit == null || quantity == null) return cents(b);
        return cents(b.add(perUnit.multiply(BigDecimal.valueOf(extra(quantity, included)))));
    }

    public static int extra(int used, Integer included) { return Math.max(0, used - (included == null ? 0 : included)); }

    /** The days from {@code from} to the end of the period, {@code from} included, as a share of the whole period. {@code end} is exclusive. */
    public static BigDecimal prorate(BigDecimal fullAmount, LocalDate from, LocalDate start, LocalDate end) {
        long total = ChronoUnit.DAYS.between(start, end), left = ChronoUnit.DAYS.between(from, end);
        if (total <= 0 || left <= 0) return cents(BigDecimal.ZERO);
        if (left >= total) return cents(fullAmount);
        return fullAmount.multiply(BigDecimal.valueOf(left)).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }

    public static BigDecimal percentOf(BigDecimal amount, BigDecimal pct) {
        return amount.multiply(pct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    public static Totals totals(List<BillingLine> lines, BigDecimal vatFraction) {
        BigDecimal ex = lines.stream().map(BillingLine::net).reduce(BigDecimal.ZERO, BigDecimal::add);
        return totals(ex, vatFraction);
    }

    public static Totals totals(BigDecimal exVat, BigDecimal vatFraction) {
        BigDecimal ex = cents(exVat), vat = cents(ex.multiply(vatFraction));
        return new Totals(ex, vat, ex.add(vat));
    }
}
