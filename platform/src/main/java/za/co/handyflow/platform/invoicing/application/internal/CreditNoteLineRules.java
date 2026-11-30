package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A credit note for some of an invoice's lines or part of their quantity. Each line is credited at the price and the VAT it
 * was invoiced with, so a mixed-rate invoice credits correctly. Pure.
 */
public final class CreditNoteLineRules {
    private CreditNoteLineRules() {}

    public record Line(UUID id, String description, BigDecimal quantity, BigDecimal lineTotal, BigDecimal vatAmount) {}
    public record Pick(UUID lineId, BigDecimal quantity) {}
    public record Result(BigDecimal subtotal, BigDecimal vat, String text) {}

    public static final int MAX_TEXT = 900;

    /** Throws IllegalArgumentException with a message for the person when the lines picked cannot be credited. */
    public static Result fromLines(List<Line> invoiceLines, List<Pick> picks) { return fromLines(invoiceLines, picks, Map.of()); }

    /** As above, but quantities already credited on each line (waiting or issued credit notes) are not available again. */
    public static Result fromLines(List<Line> invoiceLines, List<Pick> picks, Map<UUID, BigDecimal> alreadyCredited) {
        if (picks == null || picks.isEmpty()) throw new IllegalArgumentException("Pick at least one line to credit");
        BigDecimal subtotal = BigDecimal.ZERO, vat = BigDecimal.ZERO;
        List<String> parts = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (Pick p : picks) {
            Line l = invoiceLines.stream().filter(x -> x.id().equals(p.lineId())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("A line you picked is not on this invoice"));
            if (!seen.add(l.id())) throw new IllegalArgumentException("\"" + l.description() + "\" is picked twice");
            if (p.quantity() == null || p.quantity().signum() <= 0)
                throw new IllegalArgumentException("Give a quantity above zero for \"" + l.description() + "\"");
            if (l.quantity() == null || l.quantity().signum() <= 0 || p.quantity().compareTo(l.quantity()) > 0)
                throw new IllegalArgumentException("\"" + l.description() + "\" was invoiced for " + plain(l.quantity()) + ", so you cannot credit " + plain(p.quantity()));
            BigDecimal done = alreadyCredited == null ? BigDecimal.ZERO : nz(alreadyCredited.get(l.id()));
            if (done.signum() > 0) {
                BigDecimal left = l.quantity().subtract(done).max(BigDecimal.ZERO);
                if (left.signum() == 0) throw new IllegalArgumentException("\"" + l.description() + "\" has already been credited in full");
                if (p.quantity().compareTo(left) > 0)
                    throw new IllegalArgumentException("\"" + l.description() + "\" was invoiced for " + plain(l.quantity()) + " and " + plain(done) + " is already credited, so at most " + plain(left) + " more can be credited");
            }
            BigDecimal share = p.quantity().divide(l.quantity(), 10, RoundingMode.HALF_UP);
            BigDecimal sub = two(nz(l.lineTotal()).multiply(share)), v = two(nz(l.vatAmount()).multiply(share));
            subtotal = subtotal.add(sub);
            vat = vat.add(v);
            parts.add(plain(p.quantity()) + " x " + l.description());
        }
        if (subtotal.signum() <= 0) throw new IllegalArgumentException("The lines picked come to nothing to credit");
        String text = String.join("; ", parts);
        if (text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT - 3) + "...";
        return new Result(two(subtotal), two(vat), text);
    }

    /** Quantity still open to credit on a line. */
    public static BigDecimal remaining(BigDecimal invoiced, BigDecimal credited) {
        return nz(invoiced).subtract(nz(credited)).max(BigDecimal.ZERO);
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static BigDecimal two(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    private static String plain(BigDecimal q) { return q == null ? "0" : q.stripTrailingZeros().toPlainString(); }
}
