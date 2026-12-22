package za.co.handyflow.platform.hr.application.internal;

import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The shared look of every HR document (payslip, letter, EMP201 summary, tax certificate): page set-up, the tenant's letterhead,
 * panels, tables, status pills, a watermark and the running footer.
 * <p>
 * Pure Java with no Spring or database, so the HTML can be built and checked on its own. Every piece of text that comes from a
 * person or the database goes through {@link #esc(String)}; the only unescaped values are the tenant's accent colour (validated
 * {@code #RRGGBB} from {@link DocumentBranding}) and its logo (a validated image data URI).
 * <p>
 * Written for OpenHTMLtoPDF: table layout, CSS 2.1 plus paged media, Liberation Sans regular and bold only (no italics).
 */
public final class HrDocumentKit {

    private HrDocumentKit() {}

    /** The employer as it appears at the top of a document. Any value may be null; empty parts are left out. */
    public record Employer(String name, List<String> addressLines, String contactLine, String payeReference,
                           String sdlReference, String uifReference) {
        public Employer {
            addressLines = addressLines == null ? List.of() : List.copyOf(addressLines);
        }

        public static Employer named(String name) { return new Employer(name, List.of(), null, null, null, null); }

        /** "PAYE 7123456789 · UIF U123456789", or null when neither is set. */
        public String statutoryLine() {
            List<String> parts = new ArrayList<>();
            if (present(payeReference)) parts.add("PAYE " + payeReference.trim());
            if (present(uifReference)) parts.add("UIF " + uifReference.trim());
            return parts.isEmpty() ? null : String.join("  ·  ", parts);
        }
    }

    /** A label, an optional small line under it and an already formatted amount. */
    public record Item(String label, String detail, String amount) {
        public Item(String label, String amount) { this(label, null, amount); }
    }

    /** Pill colours. */
    public enum Tone { GREEN, AMBER, RED, GREY, ACCENT }

    // ── Text ─────────────────────────────────────────────────────────────────────

    public static String esc(String s) {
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
                default -> {
                    // Control characters other than tab and line breaks would make the XML the PDF engine reads invalid.
                    if (c < 0x20 && c != '\t' && c != '\n' && c != '\r') continue;
                    b.append(c);
                }
            }
        }
        return b.toString();
    }

    static boolean present(String s) { return s != null && !s.isBlank(); }

    static String or(String s, String fallback) { return present(s) ? s : fallback; }

    // ── Page ─────────────────────────────────────────────────────────────────────

    /**
     * A complete A4 document.
     *
     * @param footerLeft the running footer text (left), already plain text; the page number goes on the right
     * @param watermark  large faint text across every page (DRAFT, CANCELLED) or null
     */
    public static String page(String title, DocumentBranding brand, String footerLeft, String watermark, String body) {
        return page(title, brand, footerLeft, watermark, "", body);
    }

    /** As above, with style rules of the document's own (fixed text written by us, never tenant data). */
    public static String page(String title, DocumentBranding brand, String footerLeft, String watermark, String extraCss, String body) {
        String accent = brand.accent();
        String soft = brand.accentSoft();
        StringBuilder h = new StringBuilder(16_000);
        h.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"/><title>").append(esc(title)).append("</title><style>")
                .append(CSS)
                .append(".accent-text{color:").append(accent).append(";}")
                .append(".accent-bg{background:").append(accent).append(";color:#FFFFFF;}")
                .append(".accent-soft{background:").append(soft).append(";}")
                .append(".accent-border{border-color:").append(accent).append(";}")
                .append(".data thead th{border-bottom-color:").append(accent).append(";}")
                .append(extraCss == null ? "" : extraCss)
                .append("</style></head><body>");
        h.append("<div id=\"footer\">").append(esc(footerLeft));
        if (brand.poweredBy()) h.append("<span class=\"powered\">  ·  Prepared with HandyFlow</span>");
        h.append("</div>");
        if (present(watermark)) h.append("<div class=\"watermark\">").append(esc(watermark)).append("</div>");
        h.append("<div class=\"topbar accent-bg\"></div>");
        h.append(body);
        h.append("</body></html>");
        return h.toString();
    }

    /**
     * The letterhead and the document's title block.
     *
     * @param kicker small capitals above the title (e.g. "Payslip"); may be null
     * @param title  the big title on the right (e.g. "November 2026")
     * @param lines  small lines under the title, plain text
     */
    static String header(DocumentBranding brand, Employer employer, String kicker, String title, List<String> lines) {
        StringBuilder h = new StringBuilder();
        h.append("<table class=\"head\"><tr><td class=\"head-left\">");
        if (brand.hasLogo()) {
            h.append("<img class=\"logo\" src=\"").append(brand.logoDataUri()).append("\" alt=\"\"/>");
            h.append("<div class=\"company\">").append(esc(employer.name())).append("</div>");
        } else {
            h.append("<div class=\"company-big accent-text\">").append(esc(employer.name())).append("</div>");
        }
        for (String l : employer.addressLines()) if (present(l)) h.append("<div class=\"muted small\">").append(esc(l)).append("</div>");
        if (present(employer.contactLine())) h.append("<div class=\"muted small\">").append(esc(employer.contactLine())).append("</div>");
        if (present(employer.statutoryLine())) h.append("<div class=\"muted small\">").append(esc(employer.statutoryLine())).append("</div>");
        h.append("</td><td class=\"head-right\">");
        if (present(kicker)) h.append("<div class=\"kicker accent-text\">").append(esc(kicker)).append("</div>");
        h.append("<div class=\"title\">").append(esc(title)).append("</div>");
        if (lines != null) for (String l : lines) if (present(l)) h.append("<div class=\"muted small\">").append(esc(l)).append("</div>");
        h.append("</td></tr></table>");
        return h.toString();
    }

    /** A strip of label/value cells under the header. Values are plain text; a null value leaves the cell out. */
    static String metaStrip(List<String[]> cells) {
        StringBuilder h = new StringBuilder("<table class=\"meta accent-soft\"><tr>");
        int n = 0;
        for (String[] c : cells) {
            if (c == null || !present(c[1])) continue;
            h.append("<td").append(n++ == 0 ? " class=\"first\"" : "").append("><div class=\"label\">").append(esc(c[0]))
                    .append("</div><div class=\"v\">").append(esc(c[1])).append("</div></td>");
        }
        return h.append("</tr></table>").toString();
    }

    static String pill(String text, Tone tone) {
        String cls = switch (tone) {
            case GREEN -> "pill pill-green";
            case AMBER -> "pill pill-amber";
            case RED -> "pill pill-red";
            case GREY -> "pill pill-grey";
            case ACCENT -> "pill accent-bg";
        };
        return "<span class=\"" + cls + "\">" + esc(text) + "</span>";
    }

    /** A label and value list inside a panel. Rows with an empty value are left out. */
    static String keyValues(List<String[]> rows) {
        StringBuilder h = new StringBuilder("<table class=\"kv\">");
        for (String[] r : rows) {
            if (r == null || !present(r[1])) continue;
            h.append("<tr><td class=\"k\">").append(esc(r[0])).append("</td><td class=\"v\">").append(esc(r[1])).append("</td></tr>");
        }
        return h.append("</table>").toString();
    }

    /** A titled panel around already built HTML. */
    static String panel(String label, String innerHtml) {
        return "<div class=\"panel\"><div class=\"label\">" + esc(label) + "</div>" + innerHtml + "</div>";
    }

    /** A titled panel and its body, for {@link #panelRow(List)}. */
    record Panel(String label, String innerHtml) {}

    /** Panels side by side, all the same height (they are table cells), with a gap between them. */
    static String panelRow(List<Panel> panels) {
        StringBuilder h = new StringBuilder("<table class=\"panels section avoid\"><tr>");
        int n = Math.max(1, panels.size());
        String width = String.format(Locale.ROOT, "%.2f%%", (100.0 - 2.0 * (n - 1)) / n);
        for (int i = 0; i < panels.size(); i++) {
            if (i > 0) h.append("<td class=\"gap\" style=\"width:2%\"></td>");
            Panel p = panels.get(i);
            h.append("<td class=\"pnl\" style=\"width:").append(width).append("\"><div class=\"label\">").append(esc(p.label())).append("</div>")
                    .append(p.innerHtml()).append("</td>");
        }
        return h.append("</tr></table>").toString();
    }

    /** Two label/value lists side by side inside one panel. */
    static String twoKeyValues(List<String[]> left, List<String[]> right) {
        return "<table><tr><td style=\"width:52%;padding-right:10pt\">" + keyValues(left) + "</td><td>" + keyValues(right) + "</td></tr></table>";
    }

    /** A compact two-column list for small panels; the last row is bold when {@code boldLast}. */
    static String mini(List<Item> rows, boolean boldLast) {
        if (rows.isEmpty()) return "<div class=\"muted small\">Nothing to show.</div>";
        StringBuilder h = new StringBuilder("<table class=\"mini\">");
        for (int i = 0; i < rows.size(); i++) {
            Item r = rows.get(i);
            boolean bold = boldLast && i == rows.size() - 1;
            h.append("<tr").append(bold ? " class=\"sum\"" : "").append("><td class=\"muted\">").append(esc(r.label()))
                    .append("</td><td class=\"num\">").append(esc(r.amount())).append("</td></tr>");
        }
        return h.append("</table>").toString();
    }

    /**
     * A table of items with an amount column and an optional total row.
     *
     * @param amountHeader header of the amount column, e.g. "Amount"
     */
    static String itemTable(String heading, String amountHeader, List<Item> items, String totalLabel, String total) {
        StringBuilder h = new StringBuilder("<table class=\"data\"><thead><tr><th>").append(esc(heading))
                .append("</th><th class=\"num\">").append(esc(amountHeader)).append("</th></tr></thead><tbody>");
        if (items.isEmpty()) h.append("<tr><td class=\"muted\">None this period</td><td class=\"num muted\">—</td></tr>");
        for (Item i : items) {
            h.append("<tr><td>").append(esc(i.label()));
            if (present(i.detail())) h.append("<div class=\"sub\">").append(esc(i.detail())).append("</div>");
            h.append("</td><td class=\"num\">").append(esc(i.amount())).append("</td></tr>");
        }
        h.append("</tbody>");
        if (present(totalLabel)) {
            h.append("<tfoot><tr class=\"total\"><td>").append(esc(totalLabel)).append("</td><td class=\"num\">").append(esc(total))
                    .append("</td></tr></tfoot>");
        }
        return h.append("</table>").toString();
    }

    /** Small print at the end of a document. */
    static String fineprint(List<String> paragraphs) {
        StringBuilder h = new StringBuilder("<div class=\"fineprint\">");
        for (String p : paragraphs) if (present(p)) h.append("<p>").append(esc(p)).append("</p>");
        return h.append("</div>").toString();
    }

    // ── Masking ──────────────────────────────────────────────────────────────────

    /** "800101 ••••• 87": the date of birth part and the last two digits, as payslips usually show it. */
    static String maskId(String id) {
        if (!present(id)) return null;
        String d = id.replaceAll("\\s", "");
        if (d.length() < 8) return "•••• " + d.substring(Math.max(0, d.length() - 2));
        return d.substring(0, 6) + " ••••• " + d.substring(d.length() - 2);
    }

    /** "•••• 6789": the last four characters only. */
    static String maskTail(String value) {
        if (!present(value)) return null;
        String d = value.replaceAll("\\s", "");
        return "•••• " + d.substring(Math.max(0, d.length() - 4));
    }

    // ── Style ────────────────────────────────────────────────────────────────────

    private static final String CSS = """
            @page {
              size: A4;
              margin: 14mm 15mm 19mm 15mm;
              @bottom-left  { content: element(footer); vertical-align: top; padding-top: 5mm; }
              @bottom-right { content: "Page " counter(page) " of " counter(pages); vertical-align: top; padding-top: 5mm;
                              font-family: 'Liberation Sans', sans-serif; font-size: 7pt; color: #8A94A3; }
            }
            * { box-sizing: border-box; }
            html, body { margin: 0; padding: 0; }
            body { font-family: 'Liberation Sans', sans-serif; font-size: 8.6pt; color: #1F2733; line-height: 1.42; }
            table { border-collapse: collapse; width: 100%; }
            td, th { vertical-align: top; padding: 0; text-align: left; }
            p { margin: 0; }
            #footer { position: running(footer); font-size: 7pt; color: #8A94A3; }
            .powered { color: #A7B0BC; }
            .topbar { height: 3.2pt; margin: 0 0 11pt 0; }
            .watermark { position: fixed; top: 112mm; left: 0; width: 100%; text-align: center; font-size: 78pt; font-weight: 700;
                         color: #1F2733; opacity: 0.06; letter-spacing: .08em; transform: rotate(-28deg); z-index: 50; }

            .muted { color: #6B7685; }
            .small { font-size: 7.8pt; line-height: 1.45; }
            .num { text-align: right; white-space: nowrap; }
            .strong { font-weight: 700; }
            .label { font-size: 6.6pt; font-weight: 700; letter-spacing: .09em; text-transform: uppercase; color: #6B7685; margin-bottom: 3pt; }

            .head td { vertical-align: bottom; }
            .head-left { width: 58%; padding-right: 12pt; }
            .head-right { text-align: right; }
            .logo { max-height: 42pt; max-width: 150pt; margin-bottom: 5pt; }
            .company { font-size: 10.5pt; font-weight: 700; margin-bottom: 1pt; }
            .company-big { font-size: 17pt; font-weight: 700; line-height: 1.15; margin-bottom: 3pt; }
            .kicker { font-size: 7.4pt; font-weight: 700; letter-spacing: .16em; text-transform: uppercase; margin-bottom: 2pt; }
            .title { font-size: 19pt; font-weight: 700; color: #111827; line-height: 1.1; margin-bottom: 3pt; }

            .meta { margin-top: 11pt; }
            .meta td { padding: 6pt 10pt; border-left: 1.5pt solid #FFFFFF; }
            .meta td.first { border-left: none; }
            .meta .v { font-weight: 700; font-size: 9pt; color: #111827; }

            .pill { display: inline-block; font-size: 6.8pt; font-weight: 700; letter-spacing: .08em; text-transform: uppercase;
                    padding: 2.5pt 7pt; border-radius: 8pt; }
            .pill-green { background: #E3F4EA; color: #17663A; }
            .pill-amber { background: #FDF1DC; color: #8A4B08; }
            .pill-red   { background: #FBE4E2; color: #A12A20; }
            .pill-grey  { background: #EDF0F4; color: #4B5563; }

            .section { margin-top: 11pt; }
            .cols td.col { width: 50%; }
            .cols td.col-l { padding-right: 7pt; }
            .cols td.col-r { padding-left: 7pt; }
            .cols3 td.c3 { width: 33.33%; padding: 0 5pt; }
            .cols3 td.c3.first { padding-left: 0; }
            .cols3 td.c3.last { padding-right: 0; }

            .panel { border: 0.7pt solid #E3E7ED; border-radius: 4pt; padding: 8pt 10pt 7pt 10pt; }
            .kv td { padding: 1.5pt 0; }
            .panels { border-collapse: separate; border-spacing: 0; }
            .panels td.pnl { border: 0.7pt solid #E3E7ED; border-radius: 4pt; padding: 7pt 10pt 6pt 10pt; }
            .panels td.gap { border: none; }
            .mini tr.sum td { font-weight: 700; color: #111827; border-top: 0.5pt solid #E3E7ED; padding-top: 3pt; }
            .kv td.k { color: #6B7685; width: 42%; padding-right: 8pt; }
            .kv td.v { font-weight: 700; color: #111827; }

            .data { -fs-table-paginate: paginate; }
            .data thead th { font-size: 6.6pt; font-weight: 700; letter-spacing: .09em; text-transform: uppercase; color: #4B5563;
                             padding: 0 4pt 4pt 0; border-bottom: 1.1pt solid #1F2733; }
            .data thead th.num { padding-right: 0; text-align: right; }
            .data tbody td { padding: 3.9pt 4pt 3.9pt 0; border-bottom: 0.5pt solid #EBEEF2; }
            .data tbody td.num { padding-right: 0; }
            .data tbody tr { page-break-inside: avoid; }
            .data .sub { font-size: 7.2pt; color: #7A8492; margin-top: 1pt; }
            .data tfoot td { padding: 5.5pt 4pt 0 0; font-weight: 700; color: #111827; border-top: 1.1pt solid #1F2733; }
            .data tfoot td.num { padding-right: 0; }
            .data .code { width: 13%; color: #4B5563; font-weight: 700; }

            .band { margin-top: 11pt; }
            .band td { padding: 9pt 12pt; vertical-align: middle; }
            .band .band-label { font-size: 7.2pt; font-weight: 700; letter-spacing: .16em; text-transform: uppercase; }
            .band .band-sub { font-size: 7.6pt; margin-top: 2pt; }
            .band .band-amt { font-size: 19pt; font-weight: 700; text-align: right; white-space: nowrap; }

            .stat { font-size: 11pt; font-weight: 700; color: #111827; }
            .mini td { padding: 1.4pt 0; }
            .mini td.num { font-weight: 700; color: #111827; }

            .notice { margin-top: 11pt; padding: 7pt 10pt; border-left: 2.4pt solid #D99A2B; background: #FDF6EA; font-size: 7.9pt; }
            .notice.red { border-left-color: #C2412F; background: #FCEEEC; }
            .fineprint { margin-top: 12pt; padding-top: 7pt; border-top: 0.5pt solid #E3E7ED; font-size: 6.9pt; color: #7A8492; line-height: 1.5; }
            .fineprint p { margin-bottom: 2.5pt; }
            .avoid { page-break-inside: avoid; }
            """;
}
