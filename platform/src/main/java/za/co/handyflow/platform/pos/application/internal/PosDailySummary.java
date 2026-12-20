package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** POS-5: the owner's end-of-day email. Plain data in, HTML out (every value escaped), so it is tested alone. */
final class PosDailySummary {
    private PosDailySummary() {}

    record Tender(String method, int count, BigDecimal amount) {}
    record Day(LocalDate day, String company, int sales, BigDecimal salesTotal, BigDecimal vat, BigDecimal discount, List<Tender> tenders,
               int refunds, BigDecimal refundTotal, int voids, BigDecimal voidTotal, int openShifts, int shiftsWithDifference, BigDecimal netDifference) {}

    static String subject(Day d) {
        return PosMailRules.subject(d.company(), "Daily takings", DocumentFormat.date(d.day()));
    }

    /** True when there is something worth sending: any sale, refund, void or an open shift. */
    static boolean worthSending(Day d) { return d.sales() > 0 || d.refunds() > 0 || d.voids() > 0 || d.openShifts() > 0; }

    static String html(Day d) {
        StringBuilder s = new StringBuilder("<p><b>").append(PosMailRules.esc(d.company())).append("</b> — ").append(DocumentFormat.date(d.day())).append("</p>");
        s.append("<table cellpadding=\"3\" style=\"border-collapse:collapse\">");
        row(s, "Sales (" + d.sales() + ")", DocumentFormat.money(d.salesTotal()));
        row(s, "of which VAT", DocumentFormat.money(d.vat()));
        row(s, "Discounts given", DocumentFormat.money(d.discount()));
        row(s, "Refunds (" + d.refunds() + ")", DocumentFormat.money(d.refundTotal()));
        row(s, "Voided sales (" + d.voids() + ")", DocumentFormat.money(d.voidTotal()));
        s.append("</table>");
        if (!d.tenders().isEmpty()) {
            s.append("<p><b>By payment method</b></p><table cellpadding=\"3\" style=\"border-collapse:collapse\">");
            for (Tender t : d.tenders()) row(s, PosMailRules.esc(label(t.method())) + " (" + t.count() + ")", DocumentFormat.money(t.amount()));
            s.append("</table>");
        }
        if (d.openShifts() > 0) s.append("<p style=\"color:#B45309\">").append(d.openShifts()).append(d.openShifts() == 1 ? " shift is" : " shifts are").append(" still open.</p>");
        if (d.shiftsWithDifference() > 0) {
            BigDecimal n = d.netDifference();
            s.append("<p style=\"color:#B91C1C\">").append(d.shiftsWithDifference()).append(d.shiftsWithDifference() == 1 ? " shift closed" : " shifts closed")
                    .append(" with a cash difference, ").append(n.signum() < 0 ? "short" : "over").append(" by ").append(DocumentFormat.money(n.abs())).append(" in total.</p>");
        }
        return s.toString();
    }

    private static String label(String m) {
        if (m == null || m.isBlank()) return "";
        String t = m.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static void row(StringBuilder s, String l, String v) {
        s.append("<tr><td>").append(l).append("</td><td style=\"text-align:right\">").append(v).append("</td></tr>");
    }
}
