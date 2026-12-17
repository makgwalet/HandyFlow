package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * A3: turns the lines of a sale on account into invoice lines, with no Spring and no database.
 * Each sale line becomes one invoice line at its own VAT rate, with the exact net the sale stored. When the net per unit does not come out
 * to whole cents the line goes in as quantity 1, so the invoice never drifts from the sale by rounding the unit price.
 * If the lines do not add up to what the customer was charged (a sale-wide discount sits on the sale, not on its lines), no plan is made
 * and a person raises the invoice in Invoicing: nothing is guessed.
 */
final class PosAccountInvoiceRules {

    private PosAccountInvoiceRules() {}

    /** One stored sale line. {@code inclusive} lines hold VAT inside {@code lineTotal}. */
    record SaleLine(String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal discountAmount,
                    BigDecimal vatRate, BigDecimal vatAmount, BigDecimal lineTotal, boolean inclusive) {}

    record InvoiceLine(String description, BigDecimal quantity, BigDecimal unitNet, BigDecimal vatRate) {}

    record Plan(List<InvoiceLine> lines, String problem) {
        boolean ok() { return problem == null; }
    }

    static final String SALE_WIDE_DISCOUNT =
            "This sale's lines do not add up to what was charged, usually because of a discount on the whole sale. Raise the invoice in Invoicing.";

    /** The net (ex-VAT) of a line after its own discount. */
    static BigDecimal net(SaleLine l) {
        return l.inclusive() ? l.lineTotal().subtract(l.vatAmount())
                             : l.unitPrice().multiply(l.qty()).subtract(l.discountAmount());
    }

    static Plan plan(List<SaleLine> lines, BigDecimal saleTotal) {
        if (lines == null || lines.isEmpty()) return new Plan(List.of(), "This sale has no lines to invoice.");
        BigDecimal sum = BigDecimal.ZERO;
        for (SaleLine l : lines) sum = sum.add(net(l)).add(l.vatAmount());
        if (sum.compareTo(saleTotal) != 0) return new Plan(List.of(), SALE_WIDE_DISCOUNT);
        List<InvoiceLine> out = new ArrayList<>();
        for (SaleLine l : lines) {
            BigDecimal net = net(l);
            BigDecimal unit = l.qty().signum() > 0 ? net.divide(l.qty(), 2, RoundingMode.HALF_UP) : null;
            boolean exact = unit != null && unit.multiply(l.qty()).compareTo(net) == 0;
            if (exact) out.add(new InvoiceLine(l.name(), l.qty(), unit, l.vatRate()));
            else out.add(new InvoiceLine(l.name() + " (" + l.qty().stripTrailingZeros().toPlainString() + " units)", BigDecimal.ONE, net, l.vatRate()));
        }
        return new Plan(out, null);
    }

    /** True when this sale may be invoiced: a completed, whole sale on account for a chosen customer, not a refund. */
    static boolean eligible(String method, String status, boolean isRefund, boolean hasCustomer) {
        return "ACCOUNT".equals(method) && "COMPLETED".equals(status) && !isRefund && hasCustomer;
    }

    static final String NO_CUSTOMER = "This sale has no customer, so no invoice can be made. Raise it in Invoicing.";
    static final String NOT_ELIGIBLE = "Only a completed, whole sale paid on account can be invoiced here.";

    /** A note kept with a linked invoice when its total is not the sale's, so a person reviewing the draft knows. Null when they agree. */
    static String totalNote(BigDecimal invoiceTotal, BigDecimal saleTotal) {
        if (invoiceTotal == null || invoiceTotal.compareTo(saleTotal) == 0) return null;
        return "The draft total " + invoiceTotal.toPlainString() + " differs from the sale total " + saleTotal.toPlainString() + ". Check it before issuing.";
    }

    /** What is still owed on an invoice: total less paid less credited, never below zero. Missing paid or credited count as zero. */
    static BigDecimal owing(BigDecimal total, BigDecimal paid, BigDecimal credited) {
        BigDecimal t = total == null ? BigDecimal.ZERO : total;
        BigDecimal left = t.subtract(paid == null ? BigDecimal.ZERO : paid).subtract(credited == null ? BigDecimal.ZERO : credited);
        return left.signum() < 0 ? BigDecimal.ZERO : left;
    }
}
