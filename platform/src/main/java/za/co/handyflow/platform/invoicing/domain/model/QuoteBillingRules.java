package za.co.handyflow.platform.invoicing.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Invoicing a quote in parts: a deposit now, the balance later. Every invoice is a real part of the work, so nothing is
 * deducted afterwards and nothing is posted twice. Each quote line becomes one line (quantity 1) holding that part of
 * its price, at the line's own VAT rate; the last invoice takes whatever is left of each line, so the parts always add up
 * to the quote to the cent. Pure.
 */
public final class QuoteBillingRules {
    private QuoteBillingRules() {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public record QuoteLine(int sortOrder, String description, BigDecimal net) {}
    public record Piece(int sortOrder, String description, BigDecimal net) {}

    /** The message for the person when this part cannot be invoiced, or null. {@code billedPercent} counts invoices not voided. */
    public static String problem(BigDecimal percent, BigDecimal billedPercent, String quoteStatus) {
        if (!"ACCEPTED".equals(quoteStatus)) return "Only an accepted quote can be invoiced";
        if (percent == null || percent.signum() <= 0) return "Enter the percentage to invoice, more than 0";
        if (percent.scale() > 2 && percent.stripTrailingZeros().scale() > 2) return "Use at most two decimals for the percentage";
        BigDecimal billed = billedPercent == null ? BigDecimal.ZERO : billedPercent;
        BigDecimal left = HUNDRED.subtract(billed);
        if (left.signum() <= 0) return "This quote has already been invoiced in full";
        if (percent.compareTo(left) > 0) return "Only " + plain(left) + "% of this quote is left to invoice";
        return null;
    }

    public static boolean isFinal(BigDecimal percent, BigDecimal billedPercent) {
        BigDecimal billed = billedPercent == null ? BigDecimal.ZERO : billedPercent;
        return billed.add(percent).compareTo(HUNDRED) == 0;
    }

    /** The lines of the next invoice. {@code billedNet} is what earlier invoices took of each line, by sort order. */
    public static List<Piece> pieces(List<QuoteLine> lines, BigDecimal percent, BigDecimal billedPercent, Map<Integer, BigDecimal> billedNet) {
        boolean last = isFinal(percent, billedPercent);
        List<Piece> out = new ArrayList<>();
        for (QuoteLine l : lines) {
            BigDecimal net = nz(l.net());
            BigDecimal piece;
            String text;
            if (last) {
                piece = net.subtract(nz(billedNet == null ? null : billedNet.get(l.sortOrder())));
                text = "Balance: " + l.description();
            } else {
                piece = net.multiply(percent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
                text = (billedPercent == null || billedPercent.signum() == 0 ? "Deposit " : "Part ") + plain(percent) + "%: " + l.description();
            }
            piece = piece.setScale(2, RoundingMode.HALF_UP);
            if (piece.signum() > 0) out.add(new Piece(l.sortOrder(), text, piece));
        }
        if (out.isEmpty()) throw new IllegalArgumentException("That part of the quote comes to nothing to invoice");
        return out;
    }

    /** Whether the quote has had a part invoiced but not all of it. */
    public static boolean partlyBilled(BigDecimal billedPercent) {
        return billedPercent != null && billedPercent.signum() > 0 && billedPercent.compareTo(HUNDRED) < 0;
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static String plain(BigDecimal p) { return p.stripTrailingZeros().toPlainString(); }
}
