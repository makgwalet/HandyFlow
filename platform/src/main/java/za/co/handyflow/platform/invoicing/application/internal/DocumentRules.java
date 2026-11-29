package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The rules every quote and invoice shares (audit section 4): how a line and a document add up, which VAT rate a line may
 * carry, what must be filled in, and when an invoice can be emailed. Pure, so the screen and the server can agree on cents.
 */
public final class DocumentRules {

    public static final int MAX_LINES = 200;
    public static final int MAX_DESCRIPTION = 500;   // invoice_line_items / quote_line_items.description
    public static final int MAX_UNIT = 50;
    public static final int MAX_TITLE = 255;

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private DocumentRules() {}

    public record Line(String description, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal vatRate) {}

    public record Totals(BigDecimal subtotal, BigDecimal vat, BigDecimal total) {}

    /** Quantity times price, rounded half up to the cent: the same rounding the line entities use. */
    public static BigDecimal lineTotal(BigDecimal quantity, BigDecimal unitPrice) {
        return quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
    }

    /** The VAT on a line's total at {@code ratePercent}, rounded half up to the cent, line by line. */
    public static BigDecimal lineVat(BigDecimal lineTotal, BigDecimal ratePercent) {
        return lineTotal.multiply(ratePercent.divide(HUNDRED, 4, RoundingMode.HALF_UP)).setScale(2, RoundingMode.HALF_UP);
    }

    /** Document totals: the sum of each line's own rounded total and VAT (never a VAT worked out on the whole document). */
    public static Totals totals(List<Line> lines) {
        BigDecimal subtotal = BigDecimal.ZERO, vat = BigDecimal.ZERO;
        for (Line l : lines) {
            BigDecimal t = lineTotal(l.quantity(), l.unitPrice());
            subtotal = subtotal.add(t);
            vat = vat.add(lineVat(t, l.vatRate()));
        }
        return new Totals(subtotal, vat, subtotal.add(vat));
    }

    private static boolean tooFine(BigDecimal v) { return v.signum() != 0 && v.stripTrailingZeros().scale() > 2; }

    /** Null when every line is usable, otherwise what is wrong with the first bad one. */
    public static String linesProblem(List<Line> lines, boolean needOne) {
        if (lines == null || lines.isEmpty()) return needOne ? "Add at least one line item" : null;
        if (lines.size() > MAX_LINES) return "A document can have at most " + MAX_LINES + " lines";
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            int n = i + 1;
            if (l.description() == null || l.description().isBlank()) return "Line " + n + " needs a description";
            if (l.description().trim().length() > MAX_DESCRIPTION) return "Line " + n + " has a description longer than " + MAX_DESCRIPTION + " characters";
            if (l.unit() != null && l.unit().trim().length() > MAX_UNIT) return "Line " + n + " has a unit longer than " + MAX_UNIT + " characters";
            if (l.quantity() == null || l.quantity().signum() <= 0) return "Line " + n + " needs a quantity above zero";
            if (tooFine(l.quantity())) return "Line " + n + " has a quantity with more than two decimal places";
            if (l.unitPrice() == null || l.unitPrice().signum() < 0) return "Line " + n + " needs a unit price of zero or more";
            if (tooFine(l.unitPrice())) return "Line " + n + " has a price with more than two decimal places";
        }
        return null;
    }

    /** Null when the client is given: a saved customer, or a name for a walk-in. */
    public static String clientProblem(UUID customerId, String walkinName) {
        if (customerId == null && (walkinName == null || walkinName.isBlank()))
            return "Either a customer must be selected or a walk-in client name must be provided";
        return null;
    }

    public static String titleProblem(String title) {
        if (title == null || title.isBlank()) return "A title is required";
        if (title.trim().length() > MAX_TITLE) return "The title can be at most " + MAX_TITLE + " characters";
        return null;
    }

    /**
     * The VAT rate a line is stored with. The company's VAT status decides, not the request: a company that is not VAT
     * registered charges none, and a registered one charges its standard rate or zero (zero-rated and exempt lines). A
     * catalogue item's own non-zero rate is only a hint, because it may be older than the company's current rate.
     *
     * @param requested the rate the client sent, or null
     * @param catalogue the catalogue item's rate when the line is from the catalogue, or null
     * @throws IllegalArgumentException when a registered company is asked for any rate other than zero or its standard rate
     */
    public static BigDecimal lineRate(boolean registered, BigDecimal standard, BigDecimal requested, BigDecimal catalogue) {
        if (!registered) return BigDecimal.ZERO.setScale(2);
        BigDecimal std = standard.setScale(2, RoundingMode.HALF_UP);
        if (requested == null) {
            if (catalogue != null && catalogue.signum() == 0) return BigDecimal.ZERO.setScale(2);
            return std;
        }
        BigDecimal r = requested.setScale(2, RoundingMode.HALF_UP);
        if (r.signum() == 0 || r.compareTo(std) == 0) return r;
        throw new IllegalArgumentException("The VAT rate on a line must be 0% or the company's standard rate of " + std.stripTrailingZeros().toPlainString() + "%");
    }

    /** Only a draft can be edited. */
    public static String editProblem(String status, String what) {
        return "DRAFT".equals(status) ? null : "Only a draft " + what + " can be edited. This one is " + status.toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** Null when the invoice can be emailed now, otherwise why not. A draft is issued first; a cancelled one is not sent. */
    public static String sendProblem(String invoiceStatus, String email) {
        if ("DRAFT".equals(invoiceStatus)) return "Issue the invoice before emailing it";
        if ("CANCELLED".equals(invoiceStatus)) return "A cancelled invoice cannot be emailed";
        if (email == null || email.isBlank()) return "There is no email address on file for this client. Add one and try again";
        if (!email.contains("@")) return "The email address on file for this client is not valid";
        return null;
    }

    /** "R 1,234.50", the way the emails show amounts. */
    public static String money(BigDecimal amount) {
        return "R " + String.format(Locale.US, "%,.2f", amount);
    }
}
