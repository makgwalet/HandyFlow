package za.co.handyflow.platform.complianceservices.application.internal;

import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * The shared look of every Compliance Services document: the practice's letterhead and colour, a running header and footer, "Page X of Y", a
 * fingerprint of the content and, for drafts, a watermark. Pure: values in, HTML out, every value escaped here. The platform's HTML-to-PDF engine prints it.
 */
final class CsDocumentHtml {
    private CsDocumentHtml() {}

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_SHORT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    /** Who the document is from. {@code accent} and {@code accentSoft} are validated hex colours from {@link DocumentBranding}. */
    record Letterhead(String company, String logoDataUri, String accent, String accentSoft, String contactLine, boolean poweredBy) {
        static Letterhead of(DocumentBranding b, String contactLine) {
            return new Letterhead(b.companyName(), b.logoDataUri(), b.accent(), b.accentSoft(), contactLine, b.poweredBy());
        }
    }

    /** The whole page. {@code watermark} may be null. {@code body} is already escaped HTML built by the caller. */
    static String page(Letterhead l, String title, String number, String subtitle, String watermark, String body) {
        String fingerprint = sha256(title + "|" + number + "|" + body);
        StringBuilder h = new StringBuilder(8192);
        h.append("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>").append(e(title)).append(" ").append(e(number)).append("</title><style>")
         .append(css(l.accent(), l.accentSoft())).append("</style></head><body>");
        h.append("<div id=\"hdr\">").append(e(title)).append("<span class=\"hdr-no\">  ·  ").append(e(number)).append("</span></div>");
        h.append("<div id=\"ftr\">").append(e(l.company())).append("  ·  ").append(e(number)).append("  ·  Fingerprint ").append(fingerprint, 0, 16);
        if (l.poweredBy()) h.append("  ·  Prepared with HandyFlow");
        h.append("</div>");
        if (watermark != null) h.append("<div class=\"watermark\">").append(e(watermark)).append("</div>");

        h.append("<table class=\"lh\"><tr><td>");
        if (l.logoDataUri() != null) h.append("<img src=\"").append(e(l.logoDataUri())).append("\" alt=\"\" style=\"max-height:34pt;max-width:160pt;\">");
        else h.append("<div class=\"co\">").append(e(l.company())).append("</div>");
        if (l.contactLine() != null && !l.contactLine().isBlank()) h.append("<div class=\"muted small\">").append(e(l.contactLine())).append("</div>");
        h.append("</td><td class=\"right\"><div class=\"doc\">").append(e(title)).append("</div><div class=\"no\">").append(e(number)).append("</div>");
        if (subtitle != null && !subtitle.isBlank()) h.append("<div class=\"muted small\">").append(e(subtitle)).append("</div>");
        h.append("</td></tr></table><div class=\"rule\"></div>");
        h.append(body);
        h.append("</body></html>");
        return h.toString();
    }

    static String css(String accent, String soft) {
        return """
            @page { size: A4; margin: 20mm 18mm 20mm 18mm;
              @top-left { content: element(hdr); width: 174mm; }
              @bottom-left { content: element(ftr); width: 140mm; }
              @bottom-right { content: "Page " counter(page) " of " counter(pages); width: 28mm; white-space: nowrap; text-align: right; font-family: 'Liberation Sans', sans-serif; font-size: 7pt; color: #6B7280; } }
            @page :first { margin-top: 14mm; @top-left { content: none; } }
            * { box-sizing: border-box; }
            body { font-family: 'Liberation Sans', sans-serif; font-size: 9pt; color: #1F2937; margin: 0; line-height: 1.45; }
            table { border-collapse: collapse; width: 100%; }
            td, th { vertical-align: top; }
            p { margin: 0 0 6pt; }
            .muted { color: #6B7280; } .small { font-size: 7.5pt; } .right { text-align: right; } .strong { font-weight: 700; }
            #hdr { position: running(hdr); width: 174mm; border-bottom: .5pt solid #E5E7EB; padding-bottom: 3pt; font-size: 7pt; color: #6B7280; }
            #hdr .hdr-no { color: #111827; font-weight: 700; }
            #ftr { position: running(ftr); width: 140mm; font-size: 7pt; color: #6B7280; }
            .lh td { padding: 0; } .co { font-size: 15pt; font-weight: 700; color: ACCENT; }
            .doc { font-size: 17pt; font-weight: 700; color: ACCENT; letter-spacing: .02em; text-transform: uppercase; } .no { font-size: 10pt; font-weight: 700; }
            .rule { border-bottom: 2pt solid ACCENT; margin: 8pt 0 12pt; }
            h2 { font-size: 11pt; color: ACCENT; margin: 16pt 0 6pt; page-break-after: avoid; }
            .grid td { width: 50%; padding: 0 8pt 8pt 0; } .lbl { font-size: 6.8pt; letter-spacing: .09em; text-transform: uppercase; color: #6B7280; font-weight: 700; margin-bottom: 1pt; }
            table.t { margin: 4pt 0 8pt; } table.t th { background: SOFT; color: #374151; font-size: 7pt; text-transform: uppercase; letter-spacing: .05em; text-align: left; padding: 5pt 6pt; border: .5pt solid #D1D5DB; }
            table.t td { padding: 5pt 6pt; border: .5pt solid #D1D5DB; } table.t tr { page-break-inside: avoid; } table.t td.num, table.t th.num { text-align: right; }
            table.t tr.sec td { background: #F8FAFC; font-weight: 700; color: ACCENT; }
            table.sum { width: 55%; margin-left: 45%; } table.sum td { padding: 4pt 6pt; border-bottom: .5pt solid #E5E7EB; } table.sum tr.tot td { font-weight: 700; border-top: 1.5pt solid ACCENT; border-bottom: 0; }
            .ok { color: #15803D; font-weight: 700; } .warn { color: #B45309; font-weight: 700; } .bad { color: #B91C1C; font-weight: 700; } .grey { color: #6B7280; font-weight: 700; }
            .note { border-left: 3pt solid ACCENT; background: SOFT; padding: 6pt 8pt; margin: 8pt 0; font-size: 8.5pt; } .note.red { border-color: #B91C1C; background: #FEF2F2; color: #7F1D1D; }
            .watermark { position: fixed; top: 108mm; left: 0; width: 174mm; text-align: center; font-size: 88pt; font-weight: 700; color: rgba(148,163,184,.22); }
            """.replace("ACCENT", accent).replace("SOFT", soft);
    }

    // ---- small helpers (package-private for tests) ----

    static String e(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> { if (c >= 0x20 || c == '\n' || c == '\t') b.append(c); }
            }
        }
        return b.toString();
    }

    static String money(BigDecimal v) {
        if (v == null) return "—";
        return "R " + String.format(Locale.US, "%,.2f", v.setScale(2, java.math.RoundingMode.HALF_UP));
    }

    static String date(LocalDate d) { return d == null ? "—" : d.format(DATE); }

    static String dateShort(LocalDate d) { return d == null ? "—" : d.format(DATE_SHORT); }

    static String nvl(String s) { return s == null || s.isBlank() ? "—" : s.trim(); }

    /** PENDING_REVIEW becomes "Pending review". Never prints a raw code. */
    static String nice(String code) {
        if (code == null || code.isBlank()) return "—";
        String t = code.trim().replace('_', ' ').toLowerCase(Locale.ENGLISH);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    static String kv(String label, String value) {
        return "<td><div class=\"lbl\">" + e(label) + "</div><div>" + e(nvl(value)) + "</div></td>";
    }

    static String cell(String text, String cls) { return "<td" + (cls == null ? "" : " class=\"" + cls + "\"") + ">" + e(text) + "</td>"; }

    static String sha256(String s) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static String join(List<String> parts) { return String.join("", parts); }
}
