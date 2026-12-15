package za.co.handyflow.platform.bookings.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

/**
 * Rules for raising an invoice from a booking. Pure, so they can be tested.
 * An invoice is only ever a DRAFT; a person reviews and issues it in Invoicing.
 */
public final class BookingInvoiceRules {

    private BookingInvoiceRules() {}

    public record Refusal(String code, String message) {}

    /**
     * Why this booking cannot be invoiced yet, or empty when it can.
     * A completed booking is invoiced at its price. A no-show is invoiced only for a no-show fee the person typed in ({@code fee}).
     */
    public static Optional<Refusal> check(String status, boolean hasCustomer, BigDecimal price, BigDecimal fee, boolean alreadyInvoiced) {
        if (alreadyInvoiced) return Optional.of(new Refusal("ALREADY_INVOICED", "This booking already has an invoice."));
        boolean noShow = "NO_SHOW".equals(status);
        if (!"COMPLETED".equals(status) && !noShow) return Optional.of(new Refusal("NOT_FINISHED", "Only a completed booking can be invoiced. A no-show can be invoiced for a no-show fee."));
        if (!hasCustomer) return Optional.of(new Refusal("NO_CUSTOMER", "Link this booking to a customer first, so the invoice has someone to go to."));
        BigDecimal amount = noShow ? fee : price;
        if (amount == null || amount.signum() <= 0) {
            return Optional.of(noShow ? new Refusal("NO_FEE", "Enter the no-show fee to invoice.") : new Refusal("NO_PRICE", "This booking has no price, so there is nothing to invoice."));
        }
        if (noShow && amount.compareTo(new BigDecimal("1000000")) > 0) return Optional.of(new Refusal("FEE_TOO_BIG", "That fee looks too big."));
        return Optional.empty();
    }

    /**
     * The price before VAT, to put on the invoice line. When the shop's prices already include VAT the VAT is taken out, choosing the cent so that
     * the invoice total comes back to exactly the price shown to the customer where the rounding allows it.
     */
    public static BigDecimal netPrice(BigDecimal price, boolean pricesIncludeVat, BigDecimal ratePercent) {
        BigDecimal p = price.setScale(2, RoundingMode.HALF_UP);
        if (!pricesIncludeVat || ratePercent == null || ratePercent.signum() <= 0) return p;
        BigDecimal factor = BigDecimal.ONE.add(ratePercent.movePointLeft(2));
        BigDecimal net = p.divide(factor, 2, RoundingMode.HALF_UP);
        BigDecimal cent = new BigDecimal("0.01");
        for (BigDecimal candidate : new BigDecimal[]{net, net.subtract(cent), net.add(cent)}) {
            BigDecimal vat = candidate.multiply(ratePercent).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
            if (candidate.add(vat).compareTo(p) == 0) return candidate;
        }
        return net;
    }

    /** "Haircut with Nomsa, Tue 15 Dec 2026 09:00 (BK-2026-00043)" */
    public static String lineDescription(String service, String withWhom, LocalDate date, LocalTime start, String number, boolean noShowFee) {
        String[] days = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
        String when = days[date.getDayOfWeek().getValue() - 1] + " " + date.getDayOfMonth() + " " + months[date.getMonthValue() - 1] + " " + date.getYear()
                + " " + String.format("%02d:%02d", start.getHour(), start.getMinute());
        String what = (noShowFee ? "No-show fee: " : "") + (service == null || service.isBlank() ? "Appointment" : service);
        return what + (withWhom == null || withWhom.isBlank() ? "" : " with " + withWhom) + ", " + when + " (" + number + ")";
    }
}
