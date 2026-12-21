package za.co.handyflow.platform.complianceservices.application.internal;

import za.co.handyflow.platform.complianceservices.application.internal.CsDocumentHtml.Letterhead;
import za.co.handyflow.platform.complianceservices.dto.QuoteDtos.DisbursementView;
import za.co.handyflow.platform.complianceservices.dto.QuoteDtos.LineView;
import za.co.handyflow.platform.complianceservices.dto.QuoteDtos.QuoteView;

import static za.co.handyflow.platform.complianceservices.application.internal.CsDocumentHtml.*;

/**
 * A quote the client can read: services, fees after discount, disbursements, VAT and total, validity and terms. It never shows how a price was built
 * (hours, grades, complexity, approval limits), who approved it or why. A quote that is not yet approved is watermarked DRAFT.
 */
final class CsQuoteHtml {
    private CsQuoteHtml() {}

    static String watermark(String status) {
        if (status == null) return "DRAFT";
        return switch (status) { case "DRAFT", "PENDING_APPROVAL" -> "DRAFT"; case "WITHDRAWN" -> "WITHDRAWN"; case "DECLINED" -> "DECLINED"; default -> null; };
    }

    static String html(QuoteView q, String clientName, String clientReg) {
        String cur = q.currency() == null || q.currency().isBlank() || "ZAR".equalsIgnoreCase(q.currency()) ? "R" : q.currency().toUpperCase();
        StringBuilder b = new StringBuilder(4096);
        b.append("<table class=\"grid\"><tr>").append(kv("Prepared for", clientName)).append(kv("Valid until", date(q.validUntil()))).append("</tr><tr>")
         .append(kv("Registration number", clientReg)).append(kv("Subject", q.title())).append("</tr></table>");

        b.append("<h2>Services</h2><table class=\"t\"><tr><th>Service</th><th class=\"num\">Fee excl. VAT</th><th class=\"num\">Disbursements</th><th class=\"num\">VAT</th><th class=\"num\">Total</th></tr>");
        for (LineView l : q.lines()) {
            b.append("<tr><td><span class=\"strong\">").append(e(nvl(l.serviceName()))).append("</span>");
            if (l.description() != null && !l.description().isBlank()) b.append("<br><span class=\"muted small\">").append(e(l.description().trim())).append("</span>");
            if (l.disbursementItems() != null) for (DisbursementView d : l.disbursementItems())
                b.append("<br><span class=\"muted small\">Disbursement: ").append(e(d.description())).append(" (").append(e(money(d.amount()))).append(")</span>");
            b.append("</td>").append(cell(money(l.professional()), "num")).append(cell(money(l.disbursements()), "num")).append(cell(money(l.vat()), "num"))
             .append(cell(money(l.total()), "num")).append("</tr>");
        }
        b.append("</table><table class=\"sum\">");
        sum(b, "Professional fees", q.professional(), false);
        if (q.discountTotal() != null && q.discountTotal().signum() > 0) sum(b, "(discount already deducted)", q.discountTotal(), false);
        sum(b, "Disbursements", q.disbursements(), false);
        sum(b, "VAT " + (q.vatRatePct() == null ? "" : q.vatRatePct().stripTrailingZeros().toPlainString() + "%"), q.vat(), false);
        sum(b, "Total", q.total(), true);
        b.append("</table>");
        if (!"R".equals(cur)) b.append("<p class=\"muted small\">Amounts are in ").append(e(cur)).append(".</p>");
        if (q.notes() != null && !q.notes().isBlank()) b.append("<h2>Notes</h2><p>").append(e(q.notes().trim()).replace("\n", "<br>")).append("</p>");
        if (q.terms() != null && !q.terms().isBlank()) b.append("<h2>Terms</h2><p>").append(e(q.terms().trim()).replace("\n", "<br>")).append("</p>");
        b.append("<div class=\"note\">This quote is valid until ").append(e(date(q.validUntil()))).append(". Amounts are estimates for the services listed and exclude anything not listed.</div>");
        return b.toString();
    }

    private static void sum(StringBuilder b, String label, java.math.BigDecimal v, boolean strong) {
        b.append("<tr").append(strong ? " class=\"tot\"" : "").append("><td>").append(e(label)).append("</td><td class=\"right\">").append(e(money(v))).append("</td></tr>");
    }
}
