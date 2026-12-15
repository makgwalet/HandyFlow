package za.co.handyflow.platform.bookingagency.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * What goes on an invoice. Pure, so the sums can be tested. The hybrid model (decision D1): a monthly retainer that includes some bookings,
 * a fee for every booking above that, and any one-off lines the agency adds. Amounts are rounded to cents, half up.
 */
public final class BillingRules {

    private BillingRules() {}

    public static final int MAX_EXTRA_LINES = 20;
    public static final int MAX_DESCRIPTION = 200;

    public record ExtraLine(String description, BigDecimal quantity, BigDecimal unitPrice) {}
    /** What the client pays for contacts handled: some included, a fee for each one above that, and a fee per minute. Any of them may be null. */
    public record InteractionTerms(Integer included, BigDecimal extraFee, BigDecimal minuteFee) {}
    /** What was handled in the period (spam is not counted by the caller). */
    public record InteractionUsage(long contacts, long seconds) {}
    public record Line(String description, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount) {}

    /** The fee per extra booking is switched on only by a fee above zero. */
    public static boolean chargesPerBooking(BigDecimal extraFee) { return extraFee != null && extraFee.signum() > 0; }

    public static boolean hasRetainer(BigDecimal retainer) { return retainer != null && retainer.signum() > 0; }

    public static int included(Integer included) { return included == null ? 0 : Math.max(0, included); }

    /** Bookings above the included number, when there is a fee for them; otherwise none. */
    public static long extraBookings(Integer included, BigDecimal extraFee, long billableBookings) {
        if (!chargesPerBooking(extraFee)) return 0;
        return Math.max(0, billableBookings - included(included));
    }

    public static BigDecimal amount(BigDecimal quantity, BigDecimal unitPrice) {
        return quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
    }

    public static boolean chargesPerContact(InteractionTerms t) { return t != null && t.extraFee() != null && t.extraFee().signum() > 0; }

    public static boolean chargesPerMinute(InteractionTerms t) { return t != null && t.minuteFee() != null && t.minuteFee().signum() > 0; }

    /** True when the contact log has to be read to price this client. */
    public static boolean needsInteractions(InteractionTerms t) { return chargesPerContact(t) || chargesPerMinute(t); }

    /** Contacts above the included number, when there is a fee for them. */
    public static long extraContacts(InteractionTerms t, long contacts) {
        if (!chargesPerContact(t)) return 0;
        return Math.max(0, contacts - included(t.included()));
    }

    /** Handled time in whole minutes, rounded up: 61 seconds is 2 minutes. */
    public static long minutes(long seconds) { return seconds <= 0 ? 0 : (seconds + 59) / 60; }

    public static List<Line> lines(String monthLabel, BigDecimal retainer, Integer included, BigDecimal extraFee, long billableBookings, List<ExtraLine> extras) {
        return lines(monthLabel, retainer, included, extraFee, billableBookings, null, null, extras);
    }

    public static List<Line> lines(String monthLabel, BigDecimal retainer, Integer included, BigDecimal extraFee, long billableBookings,
                                   InteractionTerms terms, InteractionUsage usage, List<ExtraLine> extras) {
        List<Line> out = new ArrayList<>();
        boolean perBooking = chargesPerBooking(extraFee);
        if (hasRetainer(retainer)) {
            String d = "Booking management retainer, " + monthLabel;
            if (perBooking && included(included) > 0) d += " (includes " + included(included) + " booking" + (included(included) == 1 ? "" : "s") + ")";
            BigDecimal r = retainer.setScale(2, RoundingMode.HALF_UP);
            out.add(new Line(d, "month", BigDecimal.ONE, r, r));
        }
        long extra = extraBookings(included, extraFee, billableBookings);
        if (extra > 0) {
            BigDecimal fee = extraFee.setScale(2, RoundingMode.HALF_UP);
            BigDecimal q = BigDecimal.valueOf(extra);
            String d = "Extra bookings, " + monthLabel + " (" + billableBookings + " booked" + (included(included) > 0 ? ", " + included(included) + " included" : "") + ")";
            out.add(new Line(d, "booking", q, fee, amount(q, fee)));
        }
        if (usage != null) {
            long extraC = extraContacts(terms, usage.contacts());
            if (extraC > 0) {
                BigDecimal fee = terms.extraFee().setScale(2, RoundingMode.HALF_UP);
                BigDecimal q = BigDecimal.valueOf(extraC);
                int inc = included(terms.included());
                out.add(new Line("Extra contacts handled, " + monthLabel + " (" + usage.contacts() + " handled" + (inc > 0 ? ", " + inc + " included" : "") + ")", "contact", q, fee, amount(q, fee)));
            }
            long mins = minutes(usage.seconds());
            if (chargesPerMinute(terms) && mins > 0) {
                BigDecimal fee = terms.minuteFee().setScale(2, RoundingMode.HALF_UP);
                BigDecimal q = BigDecimal.valueOf(mins);
                out.add(new Line("Handling time, " + monthLabel + " (" + mins + " minute" + (mins == 1 ? "" : "s") + ")", "minute", q, fee, amount(q, fee)));
            }
        }
        if (extras != null) {
            for (ExtraLine e : extras) {
                BigDecimal price = e.unitPrice().setScale(2, RoundingMode.HALF_UP);
                BigDecimal q = e.quantity().setScale(2, RoundingMode.HALF_UP);
                out.add(new Line(e.description().trim(), "each", q, price, amount(q, price)));
            }
        }
        return out;
    }

    public static BigDecimal subtotal(List<Line> lines) {
        BigDecimal t = BigDecimal.ZERO;
        for (Line l : lines) t = t.add(l.amount());
        return t.setScale(2, RoundingMode.HALF_UP);
    }

    /** A reason the extra lines cannot be used, or null. */
    public static String extrasProblem(List<ExtraLine> extras) {
        if (extras == null) return null;
        if (extras.size() > MAX_EXTRA_LINES) return "An invoice can have at most " + MAX_EXTRA_LINES + " extra lines.";
        for (ExtraLine e : extras) {
            if (e == null || e.description() == null || e.description().isBlank()) return "Every extra line needs a description.";
            if (e.description().trim().length() > MAX_DESCRIPTION) return "An extra line description can be at most " + MAX_DESCRIPTION + " characters.";
            if (e.quantity() == null || e.quantity().signum() <= 0) return "Every extra line needs a quantity above zero.";
            if (e.unitPrice() == null) return "Every extra line needs a price.";
            if (e.quantity().compareTo(new BigDecimal("100000")) > 0 || e.unitPrice().abs().compareTo(new BigDecimal("10000000")) > 0) return "An extra line is too large.";
        }
        return null;
    }

    /** A reason the invoice cannot be made, or null. */
    public static String problem(List<Line> lines) {
        if (lines.isEmpty()) return "There is nothing to invoice. Set a retainer or a fee per extra booking or contact on this client, or add a line.";
        if (subtotal(lines).signum() <= 0) return "The invoice total must be more than zero.";
        return null;
    }

    public static String description(boolean retainer, String monthLabel) {
        return (retainer ? "Booking management retainer, " : "Booking services, ") + monthLabel;
    }
}
