package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

/**
 * A document priced in a foreign currency. The rate is rand per one unit of the currency (USD at 18.5 means R18.50 for US$1). Rand amounts are
 * what is stored and booked; the foreign amounts are what the customer sees. Pure.
 */
public final class CurrencyRules {

    public static final String BASE = "ZAR";
    public static final List<String> SUPPORTED = List.of("USD", "EUR", "GBP", "AUD", "CAD", "CNY", "JPY", "CHF", "BWP", "NAD", "SZL", "LSL", "ZMW", "MZN", "KES", "NGN", "MUR", "AED");
    private static final BigDecimal MAX_RATE = new BigDecimal("1000000");

    private CurrencyRules() {}

    public static String clean(String code) {
        return code == null || code.isBlank() ? null : code.trim().toUpperCase(Locale.ROOT);
    }

    /** True for a document in rand: no code, or ZAR. */
    public static boolean isBase(String code) {
        String c = clean(code);
        return c == null || BASE.equals(c);
    }

    /** Null when the currency and rate can be used. A rand document needs no rate. */
    public static String problem(String code, BigDecimal rate) {
        if (isBase(code)) return null;
        if (!SUPPORTED.contains(clean(code))) return "The currency " + code + " is not supported. Use one of: " + String.join(", ", SUPPORTED) + ".";
        if (rate == null || rate.signum() <= 0) return "Enter the exchange rate: how many rand one " + clean(code) + " is worth.";
        if (rate.compareTo(MAX_RATE) > 0) return "That exchange rate is too large.";
        if (rate.stripTrailingZeros().scale() > 6) return "The exchange rate can have at most 6 decimals.";
        return null;
    }

    /** Foreign amount to rand, to the cent. */
    public static BigDecimal toBase(BigDecimal foreign, BigDecimal rate) {
        return foreign.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /** Rand amount to foreign, to the cent. */
    public static BigDecimal fromBase(BigDecimal base, BigDecimal rate) {
        return base.divide(rate, 2, RoundingMode.HALF_UP);
    }

    /** What a line comes to in the foreign currency: quantity x price less the discount. */
    public static BigDecimal foreignLine(BigDecimal quantity, BigDecimal foreignPrice, BigDecimal discountPercent) {
        return DiscountRules.lineTotal(quantity, foreignPrice, discountPercent);
    }

    /** What a line comes to in rand: its foreign total at the rate. */
    public static BigDecimal baseLine(BigDecimal quantity, BigDecimal foreignPrice, BigDecimal discountPercent, BigDecimal rate) {
        return toBase(foreignLine(quantity, foreignPrice, discountPercent), rate);
    }

    /** VAT on a foreign line total at a percent rate. */
    public static BigDecimal foreignVat(BigDecimal foreignLine, BigDecimal vatRatePercent) {
        return foreignLine.multiply(vatRatePercent.divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP)).setScale(2, RoundingMode.HALF_UP);
    }

    /** The document in the foreign currency, from the facts as stored in rand. Lines carry their own foreign prices; money columns are converted. */
    public static InvoiceFacts toForeign(InvoiceFacts f, java.util.List<BigDecimal> foreignPrices, BigDecimal rate) {
        java.util.List<InvoiceFacts.Item> items = new java.util.ArrayList<>();
        BigDecimal sub = BigDecimal.ZERO, vat = BigDecimal.ZERO;
        for (int i = 0; i < f.items().size(); i++) {
            InvoiceFacts.Item it = f.items().get(i);
            BigDecimal fp = i < foreignPrices.size() && foreignPrices.get(i) != null ? foreignPrices.get(i) : fromBase(it.unitPrice(), rate);
            BigDecimal line = foreignLine(it.quantity(), fp, it.discountPercent());
            BigDecimal v = foreignVat(line, it.vatRate() == null ? BigDecimal.ZERO : it.vatRate());
            sub = sub.add(line);
            vat = vat.add(v);
            items.add(new InvoiceFacts.Item(it.description(), it.unit(), it.quantity(), fp, it.vatRate(), line, v, it.discountPercent()));
        }
        BigDecimal total = sub.add(vat);
        return new InvoiceFacts(f.customerId(), f.number(), f.status(), f.title(), f.notes(), sub, vat, total,
                conv(f.amountPaid(), rate), conv(f.creditedAmount(), rate), conv(f.writtenOffAmount(), rate), conv(f.balanceDue(), rate),
                f.walkinName(), f.walkinEmail(), f.walkinPhone(), items, f.customerReference(), f.walkinAddress(), f.walkinVatNumber());
    }

    private static BigDecimal conv(BigDecimal base, BigDecimal rate) {
        return base == null ? null : fromBase(base, rate);
    }

    /** The line printed with the document so the customer sees the rand figures the books carry. */
    public static String note(String code, BigDecimal rate, BigDecimal baseTotal, BigDecimal baseVat) {
        return "Amounts are in " + clean(code) + ". Exchange rate used: R" + rate.stripTrailingZeros().toPlainString() + " per " + clean(code)
                + ". Rand equivalent: R" + baseTotal.setScale(2, RoundingMode.HALF_UP).toPlainString()
                + (baseVat != null && baseVat.signum() != 0 ? " (VAT R" + baseVat.setScale(2, RoundingMode.HALF_UP).toPlainString() + ")." : ".");
    }
}
