package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * The till slip for a gift card sale (G8, OD-13). Pure. It is a slip, not a tax invoice, and says nothing about tax: a card sale is not goods, and how it is
 * treated is the accountant's call. It shows the masked card only; the code is never printed here.
 */
final class PosCardSlipRules {

    private PosCardSlipRules() {}

    static final String PREFIX = "GCS-";
    private static final ZoneId ZONE_SA = ZoneId.of("Africa/Johannesburg");

    /** GCS-000001. Six digits at least; a seventh simply widens the number. */
    static String number(long n) {
        if (n < 1) throw new IllegalArgumentException("A slip number starts at 1");
        return PREFIX + String.format("%06d", n);
    }

    /** Escapes text for HTML, so a name or reference typed by anyone cannot add markup to a slip. */
    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    static String money(BigDecimal v) { return v == null ? "" : "R " + v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(); }

    static String method(String m) {
        return switch (m == null ? "" : m) { case "CASH" -> "Cash"; case "CARD" -> "Card"; case "EFT" -> "EFT"; default -> esc(m); };
    }

    /** The slip. {@code printCount} is how many times it has been printed including this one; 2 or more adds a REPRINT line. */
    static String html(String business, String address, String phone, String slipNumber, Instant issuedAt, String cashier, String maskedCode,
                       BigDecimal amount, String paymentMethod, BigDecimal tendered, BigDecimal change, String reference, int printCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("<html><body style='font-family:monospace;max-width:300px;margin:0 auto'>");
        if (printCount > 1) sb.append("<div style='text-align:center;font-weight:bold'>*** REPRINT ").append(printCount - 1).append(" ***</div>");
        sb.append("<div style='text-align:center'><strong>").append(esc(business)).append("</strong><br/>");
        if (address != null && !address.isBlank()) sb.append(esc(address)).append("<br/>");
        if (phone != null && !phone.isBlank()) sb.append("Tel: ").append(esc(phone)).append("<br/>");
        sb.append("</div><hr/>");
        sb.append("<div style='text-align:center'><strong>GIFT CARD SALE</strong></div>");
        sb.append("<div>Slip: ").append(esc(slipNumber)).append("<br/>");
        sb.append("Date: ").append(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm").withZone(ZONE_SA).format(issuedAt)).append("<br/>");
        if (cashier != null && !cashier.isBlank()) sb.append("Cashier: ").append(esc(cashier)).append("<br/>");
        sb.append("Card: ").append(esc(maskedCode)).append("</div><hr/>");
        sb.append("<table width='100%'>");
        sb.append("<tr><td><strong>Card value</strong></td><td align='right'><strong>").append(money(amount)).append("</strong></td></tr>");
        sb.append("<tr><td>Paid by</td><td align='right'>").append(method(paymentMethod)).append("</td></tr>");
        if ("CASH".equals(paymentMethod) && tendered != null) {
            sb.append("<tr><td>Cash</td><td align='right'>").append(money(tendered)).append("</td></tr>");
            sb.append("<tr><td>Change</td><td align='right'>").append(money(change == null ? BigDecimal.ZERO : change)).append("</td></tr>");
        }
        if (reference != null && !reference.isBlank()) sb.append("<tr><td>Reference</td><td align='right'>").append(esc(reference)).append("</td></tr>");
        sb.append("</table><hr/>");
        sb.append("<div style='font-size:11px'>Keep this slip. The card's code is given once, at the till, and is not printed here.</div>");
        sb.append("<div style='text-align:center'>Thank you!</div>");
        sb.append("</body></html>");
        return sb.toString();
    }
}
