package za.co.handyflow.platform.warehousing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * What the invoice PDF says about the activity charges behind the handling fee. Pure: no database, no PDF library. The charges are only
 * listed, never recalculated; each amount is the one frozen when the charge was written.
 */
final class WhseInvoiceChargeRules {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    private WhseInvoiceChargeRules() {}

    /** One charge as the PDF needs it. */
    record Charge(LocalDate date, String eventType, String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount) {}

    /** One printed row. */
    record Row(String date, String description, String quantity, String unitPrice, String amount) {}

    static String eventWording(String eventType) {
        if (eventType == null) return "Service";
        return switch (eventType) {
            case "RECEIPT" -> "Receipt of goods";
            case "PALLET_RECEIVED" -> "Pallets received";
            case "ORDER" -> "Order shipped";
            case "ORDER_LINE" -> "Order lines picked";
            case "UNIT_PICKED" -> "Units picked";
            case "CARTON_PACKED" -> "Cartons packed";
            default -> "Service";
        };
    }

    /** The charge's own description when it has one (manual charges), otherwise the wording for its event. */
    static String describe(Charge c) {
        return c.description() != null && !c.description().isBlank() ? c.description().trim() : eventWording(c.eventType());
    }

    static List<Row> rows(List<Charge> charges) {
        if (charges == null) return List.of();
        return charges.stream().map(c -> new Row(c.date() == null ? "" : c.date().format(DATE_FMT), describe(c), plain(c.quantity()),
                money(c.unitPrice()), money(c.amount()))).toList();
    }

    /** The sum of the listed amounts. */
    static BigDecimal total(List<Charge> charges) {
        BigDecimal t = BigDecimal.ZERO;
        if (charges != null) for (Charge c : charges) if (c.amount() != null) t = t.add(c.amount());
        return t.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * A sentence for under the list when the listed charges do not add up to the invoice's handling fee (for example an invoice prepared
     * before the client's switch was on, or a fee changed by hand); null when they agree. Nothing is hidden or adjusted.
     */
    static String mismatchNote(List<Charge> charges, BigDecimal handlingFee) {
        BigDecimal listed = total(charges);
        BigDecimal fee = handlingFee == null ? BigDecimal.ZERO : handlingFee.setScale(2, RoundingMode.HALF_UP);
        if (listed.compareTo(fee) == 0) return null;
        return "The charges listed add up to " + listed.toPlainString() + "; the handling fee on this invoice is " + fee.toPlainString() + ".";
    }

    private static String plain(BigDecimal n) { return n == null ? "" : n.stripTrailingZeros().toPlainString(); }

    /** At the precision it was stored with, and at least two decimals, so the rows add up exactly to the total. */
    private static String money(BigDecimal n) {
        if (n == null) return "";
        BigDecimal s = n.stripTrailingZeros();
        return s.setScale(Math.max(2, s.scale()), RoundingMode.UNNECESSARY).toPlainString();
    }
}
