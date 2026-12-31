package za.co.handyflow.platform.billing.invoicing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One line of an invoice.
 *
 * @param gross    before discount @param net after it; the two differ by exactly {@code discountAmount}
 * @param discountSource says which single discount was used, for example "VOLUME:5 modules"; null without a discount
 * @param from     first day it covers @param to the day after the last
 * @param sourceId the unbilled period, tier change or usage count the line settles, so it is charged once
 */
public record BillingLine(Kind kind, String moduleKey, String tierCode, String description, int quantity, BigDecimal unitPrice, BigDecimal gross,
                          BigDecimal discountPct, BigDecimal discountAmount, String discountSource, BigDecimal net, Every every,
                          LocalDate from, LocalDate to, UUID sourceId) {

    public enum Kind { PLATFORM, MODULE, SEATS, WORKERS, PRORATION, TRIAL, UNITS }

    public enum Every { MONTH, YEAR, ONCE }

    static BillingLine full(Kind kind, String moduleKey, String tierCode, String description, int quantity, BigDecimal unitPrice, BigDecimal gross,
                            Every every, LocalDate from, LocalDate to, UUID sourceId) {
        BigDecimal g = InvoiceMath.cents(gross), none = InvoiceMath.cents(BigDecimal.ZERO);
        return new BillingLine(kind, moduleKey, tierCode, description, quantity, InvoiceMath.cents(unitPrice), g, none, none, null, g, every, from, to, sourceId);
    }

    BillingLine less(Discounts.Discount d) {
        BigDecimal off = d == null ? BigDecimal.ZERO : InvoiceMath.percentOf(gross, d.pct());
        if (off.signum() <= 0) return this;
        return new BillingLine(kind, moduleKey, tierCode, description, quantity, unitPrice, gross, d.pct(), off, d.source(), gross.subtract(off), every, from, to, sourceId);
    }
}
