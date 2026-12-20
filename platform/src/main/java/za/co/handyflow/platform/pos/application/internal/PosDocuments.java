package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * POS-4: the sale / tax invoice / credit note and the Z-report, built as finished HTML in code (every value escaped here) and
 * printed by the shared renderer through the pass-through template {@code pos-document}. Plain data in, HTML out: no database,
 * no Spring, so it is tested alone. One layout serves A4 and an 80 mm slip.
 */
final class PosDocuments {
    private PosDocuments() {}

    record Business(String name, List<String> lines, String vatNumber) {}
    record Buyer(String name, String address, String vatNumber) {
        boolean any() { return !blank(name) || !blank(address) || !blank(vatNumber); }
    }
    record Line(String name, String sku, BigDecimal qty, BigDecimal unitPrice, BigDecimal discountPct, BigDecimal vatRate, BigDecimal lineTotal) {}
    record Doc(PosTaxDocRules.Kind kind, String number, String when, String cashier, Buyer buyer, List<Line> lines,
               BigDecimal discount, BigDecimal vat, BigDecimal total, String paymentMethod, BigDecimal tendered, BigDecimal change,
               String originalNumber, String originalWhen, String reason) {}

    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> b.append("&amp;"); case '<' -> b.append("&lt;"); case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;"); case '\'' -> b.append("&#39;");
                default -> { if (c >= 32 || c == '\n' || c == '\t') b.append(c); }
            }
        }
        return b.toString();
    }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static String money(BigDecimal v) { return DocumentFormat.money(v); }
    private static String words(String s) {
        if (blank(s)) return "";
        String t = s.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String css(boolean slip) {
        return (slip
                ? "@page { size: 80mm auto; margin: 4mm } body { font-size: 8.5pt; width: 72mm; }"
                : "@page { size: A4; margin: 15mm 16mm 18mm 16mm; @bottom-right { content: \"Page \" counter(page) \" of \" counter(pages); font-size: 7pt; color: #64748B; } } body { font-size: 9.5pt; }")
                + """
                * { box-sizing: border-box; }
                body { font-family: 'Liberation Sans', sans-serif; color: #1F2937; margin: 0; line-height: 1.4; }
                table { border-collapse: collapse; width: 100%; }
                td, th { vertical-align: top; padding: 2px 0; text-align: left; }
                .n { text-align: right; white-space: nowrap; }
                .c { text-align: center; }
                h1 { font-size: 15pt; margin: 8px 0 2px 0; }
                .muted { color: #64748B; }
                .sub { color: #64748B; font-size: 0.85em; }
                .rule { border-top: 1px solid #CBD5E1; margin: 8px 0; }
                .head th { border-bottom: 1px solid #1F2937; font-size: 0.85em; }
                .tot td { padding: 2px 0; } .grand td { font-weight: bold; font-size: 1.15em; border-top: 1px solid #1F2937; padding-top: 4px; }
                .warn { border: 1px solid #B91C1C; color: #B91C1C; padding: 5px 8px; margin: 8px 0; }
                .logo { max-height: 48px; max-width: 160px; }
                """;
    }

    private static String head(DocumentBranding brand, Business b, boolean slip) {
        StringBuilder h = new StringBuilder();
        if (brand != null && brand.hasLogo()) h.append("<div class=\"").append(slip ? "c" : "").append("\"><img class=\"logo\" src=\"").append(brand.logoDataUri()).append("\"/></div>");
        h.append("<div class=\"").append(slip ? "c " : "").append("accent-text\" style=\"font-weight:bold;font-size:").append(slip ? "11" : "13").append("pt\">").append(esc(b.name())).append("</div>");
        for (String l : b.lines()) h.append("<div class=\"").append(slip ? "c " : "").append("sub\">").append(esc(l)).append("</div>");
        if (!blank(b.vatNumber())) h.append("<div class=\"").append(slip ? "c " : "").append("sub\">VAT no. ").append(esc(b.vatNumber())).append("</div>");
        return h.toString();
    }

    private static String page(DocumentBranding brand, boolean slip, String body) {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"/><style>" + css(slip) + (brand == null ? "" : brand.css())
                + "</style></head><body>" + body + "</body></html>";
    }

    /** The sale, tax invoice or credit note. */
    static String document(DocumentBranding brand, Business biz, Doc d, boolean slip) {
        PosTaxDocRules.Kind k = d.kind();
        StringBuilder s = new StringBuilder(head(brand, biz, slip));
        s.append("<h1").append(slip ? " class=\"c\"" : "").append(">").append(esc(k.title)).append("</h1>");
        s.append("<table class=\"tot\"><tr><td>").append(k.isRefund() ? "Credit no." : "No.").append("</td><td class=\"n\">").append(esc(d.number())).append("</td></tr>");
        s.append("<tr><td>Date</td><td class=\"n\">").append(esc(d.when())).append("</td></tr>");
        if (!blank(d.cashier())) s.append("<tr><td>Served by</td><td class=\"n\">").append(esc(d.cashier())).append("</td></tr>");
        if (k.isRefund() && !blank(d.originalNumber())) {
            s.append("<tr><td>Credit for</td><td class=\"n\">").append(esc(d.originalNumber())).append(blank(d.originalWhen()) ? "" : " of " + esc(d.originalWhen())).append("</td></tr>");
        }
        if (k.isRefund() && !blank(d.reason())) s.append("<tr><td>Reason</td><td class=\"n\">").append(esc(d.reason())).append("</td></tr>");
        s.append("</table>");

        Buyer by = d.buyer();
        if (by != null && by.any()) {
            s.append("<div class=\"rule\"></div><div class=\"sub\">").append(k.isRefund() ? "Credited to" : "Sold to").append("</div><div><b>").append(esc(by.name())).append("</b></div>");
            if (!blank(by.address())) s.append("<div>").append(esc(by.address())).append("</div>");
            if (!blank(by.vatNumber())) s.append("<div>VAT no. ").append(esc(by.vatNumber())).append("</div>");
        }
        List<String> missing = PosTaxDocRules.buyerMissing(k, by == null ? null : by.name(), by == null ? null : by.address());
        if (!missing.isEmpty()) {
            s.append("<div class=\"warn\">A tax invoice over R5 000 must show ").append(esc(String.join(" and ", missing))).append(". Add them and print again.</div>");
        }

        s.append("<div class=\"rule\"></div><table><tr class=\"head\"><th>Item</th><th class=\"n\">Qty</th>");
        if (!slip) s.append("<th class=\"n\">Price</th>");
        s.append("<th class=\"n\">Amount</th></tr>");
        for (Line l : d.lines()) {
            s.append("<tr><td>").append(esc(l.name()));
            StringBuilder sub = new StringBuilder();
            if (!blank(l.sku())) sub.append(esc(l.sku()));
            if (l.discountPct() != null && l.discountPct().signum() > 0) sub.append(sub.length() > 0 ? " · " : "").append(DocumentFormat.percent(l.discountPct())).append(" discount");
            if (k.showsVat() && l.vatRate() != null && !slip) sub.append(sub.length() > 0 ? " · " : "").append("VAT ").append(DocumentFormat.percent(l.vatRate()));
            if (sub.length() > 0) s.append("<div class=\"sub\">").append(sub).append("</div>");
            s.append("</td><td class=\"n\">").append(DocumentFormat.qty(l.qty())).append("</td>");
            if (!slip) s.append("<td class=\"n\">").append(money(l.unitPrice())).append("</td>");
            s.append("<td class=\"n\">").append(money(l.lineTotal())).append("</td></tr>");
        }
        s.append("</table><div class=\"rule\"></div><table class=\"tot\">");
        if (d.discount() != null && d.discount().signum() > 0) s.append("<tr><td>Discount given</td><td class=\"n\">").append(money(d.discount())).append("</td></tr>");
        if (k.showsVat()) {
            BigDecimal excl = d.total().subtract(d.vat() == null ? BigDecimal.ZERO : d.vat());
            s.append("<tr><td>").append(k.isRefund() ? "Credit excluding VAT" : "Total excluding VAT").append("</td><td class=\"n\">").append(money(excl)).append("</td></tr>");
            s.append("<tr><td>VAT</td><td class=\"n\">").append(money(d.vat())).append("</td></tr>");
        }
        s.append("<tr class=\"grand\"><td>").append(k.isRefund() ? "Total credited" : "Total").append(k.showsVat() ? " (including VAT)" : "").append("</td><td class=\"n\">").append(money(d.total())).append("</td></tr>");
        if (!blank(d.paymentMethod())) {
            s.append("<tr><td>").append(k.isRefund() ? "Refunded to" : "Paid by").append("</td><td class=\"n\">").append(esc(words(d.paymentMethod()))).append("</td></tr>");
        }
        if (!k.isRefund() && d.tendered() != null && d.tendered().signum() > 0) s.append("<tr><td>Tendered</td><td class=\"n\">").append(money(d.tendered())).append("</td></tr>");
        if (!k.isRefund() && d.change() != null && d.change().signum() > 0) s.append("<tr><td>Change</td><td class=\"n\">").append(money(d.change())).append("</td></tr>");
        s.append("</table>");
        s.append("<div class=\"rule\"></div><div class=\"sub ").append(slip ? "c" : "").append("\">Thank you for your business.</div>");
        return page(brand, slip, s.toString());
    }

    // ── Z-report ────────────────────────────────────────────────────────────

    record Tender(String method, int count, BigDecimal amount) {}
    record Z(String shift, LocalDate day, String openedBy, String closedBy, String opened, String closed,
             BigDecimal grossSales, BigDecimal vat, BigDecimal discount, BigDecimal netSales, int sales, int refunds, BigDecimal refundTotal,
             BigDecimal float0, BigDecimal expected, BigDecimal counted, BigDecimal variance, List<Tender> tenders) {}

    static String zReport(DocumentBranding brand, Business biz, Z z, boolean slip) {
        StringBuilder s = new StringBuilder(head(brand, biz, slip));
        s.append("<h1").append(slip ? " class=\"c\"" : "").append(">Z-report</h1><table class=\"tot\">");
        row(s, "Shift", esc(z.shift())); row(s, "Day", z.day() == null ? "" : DocumentFormat.date(z.day()));
        row(s, "Opened", esc(z.opened()) + (blank(z.openedBy()) ? "" : " · " + esc(z.openedBy())));
        row(s, "Closed", blank(z.closed()) ? "Still open" : esc(z.closed()) + (blank(z.closedBy()) ? "" : " · " + esc(z.closedBy())));
        s.append("</table><div class=\"rule\"></div><table class=\"tot\">");
        row(s, "Sales (" + z.sales() + ")", money(z.netSales()));
        row(s, "of which VAT", money(z.vat()));
        row(s, "Discounts given", money(z.discount()));
        row(s, "Refunds (" + z.refunds() + ")", money(z.refundTotal()));
        s.append("</table><div class=\"rule\"></div><div class=\"sub\">Takings by payment method</div><table class=\"tot\">");
        for (Tender t : z.tenders()) row(s, esc(words(t.method())) + " (" + t.count() + ")", money(t.amount()));
        s.append("</table><div class=\"rule\"></div><div class=\"sub\">Cash drawer</div><table class=\"tot\">");
        row(s, "Opening float", money(z.float0()));
        row(s, "Expected", money(z.expected()));
        row(s, "Counted", z.counted() == null ? "Not counted" : money(z.counted()));
        BigDecimal v = z.variance();
        row(s, "Difference", v == null ? "" : v.signum() == 0 ? "Exact" : v.signum() > 0 ? "Over by " + money(v) : "Short by " + money(v.negate()));
        s.append("</table>");
        if (!slip) s.append("<table style=\"margin-top:26px\"><tr><td style=\"width:48%\"><div class=\"rule\"></div>Cashier</td><td style=\"width:4%\"></td><td style=\"width:48%\"><div class=\"rule\"></div>Manager</td></tr></table>");
        return page(brand, slip, s.toString());
    }

    private static void row(StringBuilder s, String l, String v) {
        s.append("<tr><td>").append(l).append("</td><td class=\"n\">").append(v).append("</td></tr>");
    }

    static BigDecimal zero(BigDecimal v) { return v == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : v; }
}
