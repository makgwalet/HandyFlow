package za.co.handyflow.platform.accountant.application.internal.documents;

import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.util.List;

/**
 * The shared look of every Accountant document: page set-up, letterhead, title block, meta strip, party cards, tables,
 * totals, payment panel, watermark, running header and footer.
 *
 * <p>Pure Java and written for OpenHTMLtoPDF: CSS 2.1 with tables for layout, no flexbox, grid or CSS variables, and only
 * the two embedded Liberation Sans weights (400 and 700, no italics). Every piece of text that reaches the page goes
 * through {@link #esc}; the only unescaped CSS is {@link DocumentBranding#css()}, which is validated hex.
 */
public final class AccDocKit {

    private AccDocKit() {}

    /** Neutral ink colours used everywhere; the tenant accent comes from {@link DocumentBranding#css()}. */
    static final String INK = "#0F172A", BODY = "#1F2937", MUTED = "#64748B", RULE = "#E2E8F0", PANEL = "#F8FAFC";

    // ── escaping ──────────────────────────────────────────────────────────────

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
                    // Drop control characters that would make the XML parser fail; keep tab and newline.
                    if (c < 0x20 && c != '\n' && c != '\t') continue;
                    b.append(c);
                }
            }
        }
        return b.toString();
    }

    static boolean blank(String s) { return s == null || s.isBlank(); }

    // ── page ──────────────────────────────────────────────────────────────────

    /**
     * A whole document. {@code runningTitle} is printed at the top of page 2 onwards; {@code footer} at the bottom left of
     * every page next to "Page X of Y"; {@code watermark} (DRAFT, VOID, …) faintly across every page when not blank.
     */
    public static String page(String title, DocumentBranding brand, String runningTitle, String footer, String watermark, String body) {
        StringBuilder h = new StringBuilder(8192);
        h.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"/><title>").append(esc(title)).append("</title>");
        h.append("<style>").append(CSS).append("</style>");
        h.append("<style>").append(brand.css()).append(EXTRA_ACCENT.replace("#ACCENT", brand.accent()).replace("#SOFT", brand.accentSoft())).append("</style>");
        h.append("</head><body>");
        h.append("<div id=\"run-head\"><table><tr><td>").append(esc(brand.companyName())).append("</td><td class=\"r\">")
                .append(esc(runningTitle)).append("</td></tr></table></div>");
        h.append("<div id=\"run-foot\">").append(esc(footer)).append("</div>");
        if (!blank(watermark)) h.append("<div class=\"watermark\">").append(esc(watermark)).append("</div>");
        h.append("<div class=\"bar accent-bg\"></div>");
        h.append(body);
        h.append("</body></html>");
        return h.toString();
    }

    // ── letterhead and title ──────────────────────────────────────────────────

    /** Logo (or the firm name in the accent colour) on the left; address, contact and registration lines on the right. */
    public static String letterhead(DocumentBranding brand, AccDocModels.Firm firm) {
        StringBuilder h = new StringBuilder();
        h.append("<table class=\"lh\"><tr><td class=\"lh-l\">");
        if (brand.hasLogo()) {
            h.append("<img class=\"logo\" src=\"").append(brand.logoDataUri()).append("\" alt=\"\"/>");
            h.append("<div class=\"firm-sm\">").append(esc(firm.name())).append("</div>");
        } else {
            h.append("<div class=\"firm-big accent-text\">").append(esc(firm.name())).append("</div>");
        }
        if (!blank(firm.tagline())) h.append("<div class=\"muted small\">").append(esc(firm.tagline())).append("</div>");
        h.append("</td><td class=\"lh-r\">");
        for (String l : firm.addressLines()) h.append("<div>").append(esc(l)).append("</div>");
        for (String l : firm.contactLines()) h.append("<div>").append(esc(l)).append("</div>");
        if (!firm.registrationLines().isEmpty()) {
            h.append("<div class=\"lh-reg\">");
            for (String l : firm.registrationLines()) h.append("<div>").append(esc(l)).append("</div>");
            h.append("</div>");
        }
        h.append("</td></tr></table>");
        return h.toString();
    }

    /** The document type in large type, its number under it, and an optional status pill on the right. */
    public static String titleBlock(String docType, String number, String pillText, String pillTone) {
        StringBuilder h = new StringBuilder();
        h.append("<table class=\"tb\"><tr><td>");
        h.append("<div class=\"doc-type accent-text\">").append(esc(docType)).append("</div>");
        if (!blank(number)) h.append("<div class=\"doc-no\">").append(esc(number)).append("</div>");
        h.append("</td><td class=\"r\" style=\"vertical-align:bottom\">");
        if (!blank(pillText)) h.append(pill(pillText, pillTone));
        h.append("</td></tr></table>");
        return h.toString();
    }

    /** tone: ok, warn, bad, neutral, accent. */
    public static String pill(String text, String tone) {
        String cls = switch (tone == null ? "neutral" : tone) {
            case "ok" -> "pill pill-ok";
            case "warn" -> "pill pill-warn";
            case "bad" -> "pill pill-bad";
            case "accent" -> "pill accent-bg";
            default -> "pill pill-neutral";
        };
        return "<span class=\"" + cls + "\">" + esc(text) + "</span>";
    }

    /** A strip of labelled facts across the page. The last cell can be emphasised (an amount due). */
    public static String metaStrip(List<AccDocModels.Fact> facts, boolean emphasiseLast) {
        if (facts.isEmpty()) return "";
        StringBuilder h = new StringBuilder("<table class=\"meta\"><tr>");
        for (int i = 0; i < facts.size(); i++) {
            AccDocModels.Fact f = facts.get(i);
            boolean last = i == facts.size() - 1;
            h.append("<td").append(last && emphasiseLast ? " class=\"meta-em accent-bg\"" : "").append(">");
            h.append("<div class=\"lbl").append(last && emphasiseLast ? " lbl-inv" : "").append("\">").append(esc(f.label())).append("</div>");
            h.append("<div class=\"v\">").append(esc(f.value())).append("</div></td>");
        }
        h.append("</tr></table>");
        return h.toString();
    }

    /** Two side-by-side cards; either may be null. */
    public static String cards(String leftLabel, AccDocModels.Party left, String rightLabel, AccDocModels.Party right) {
        StringBuilder h = new StringBuilder("<table class=\"cards\"><tr>");
        h.append("<td class=\"card-cell\">").append(left == null ? "" : card(leftLabel, left)).append("</td>");
        h.append("<td class=\"gap\"></td>");
        h.append("<td class=\"card-cell\">").append(right == null ? "" : card(rightLabel, right)).append("</td>");
        h.append("</tr></table>");
        return h.toString();
    }

    public static String card(String label, AccDocModels.Party p) {
        StringBuilder h = new StringBuilder("<div class=\"card\">");
        h.append("<div class=\"lbl\">").append(esc(label)).append("</div>");
        h.append("<div class=\"party\">").append(esc(p.name())).append("</div>");
        for (String l : p.lines()) h.append("<div class=\"muted\">").append(esc(l)).append("</div>");
        if (!p.facts().isEmpty()) {
            h.append("<table class=\"kv mt4\">");
            for (AccDocModels.Fact f : p.facts())
                h.append("<tr><td class=\"k\">").append(esc(f.label())).append("</td><td class=\"v\">").append(esc(f.value())).append("</td></tr>");
            h.append("</table>");
        }
        h.append("</div>");
        return h.toString();
    }

    public static String sectionHeading(String text) {
        return "<div class=\"sec\"><span class=\"sec-t\">" + esc(text) + "</span></div>";
    }

    // ── tables ────────────────────────────────────────────────────────────────

    /**
     * A data table. {@code widths} are percentages; {@code numeric[i]} right-aligns a column. Each row's first cell may
     * carry a sub-line after a {@code \n}. Rows flagged in {@code strong} are printed bold with a rule above (subtotals).
     */
    public static String table(List<String> heads, int[] widths, boolean[] numeric, List<List<String>> rows, List<Boolean> strong) {
        StringBuilder h = new StringBuilder("<table class=\"grid\"><thead><tr>");
        for (int i = 0; i < heads.size(); i++)
            h.append("<th style=\"width:").append(widths[i]).append("%\"").append(numeric[i] ? " class=\"n\"" : "").append(">")
                    .append(esc(heads.get(i))).append("</th>");
        h.append("</tr></thead><tbody>");
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            boolean bold = strong != null && r < strong.size() && Boolean.TRUE.equals(strong.get(r));
            h.append("<tr").append(bold ? " class=\"sub-total\"" : (r % 2 == 1 ? " class=\"zebra\"" : "")).append(">");
            for (int c = 0; c < row.size(); c++) {
                String cell = row.get(c) == null ? "" : row.get(c);
                h.append("<td").append(numeric[c] ? " class=\"n\"" : "").append(">");
                if (c == 0 && cell.contains("\n")) {
                    int nl = cell.indexOf('\n');
                    h.append("<div class=\"d\">").append(esc(cell.substring(0, nl))).append("</div>")
                            .append("<div class=\"s\">").append(esc(cell.substring(nl + 1))).append("</div>");
                } else {
                    h.append(esc(cell));
                }
                h.append("</td>");
            }
            h.append("</tr>");
        }
        h.append("</tbody></table>");
        return h.toString();
    }

    /** Totals on the right, an optional panel on the left (how to pay, notes). */
    public static String totalsBlock(String leftHtml, List<AccDocModels.Fact> rows, AccDocModels.Fact grand,
                                     List<AccDocModels.Fact> after, AccDocModels.Fact due) {
        StringBuilder h = new StringBuilder("<table class=\"tot-wrap\"><tr><td class=\"tot-l\">");
        h.append(leftHtml == null ? "" : leftHtml);
        h.append("</td><td class=\"tot-r\"><table class=\"tot\">");
        for (AccDocModels.Fact f : rows) h.append(row(f, "muted"));
        if (grand != null) h.append("<tr class=\"grand\"><td>").append(esc(grand.label())).append("</td><td class=\"n\">").append(esc(grand.value())).append("</td></tr>");
        for (AccDocModels.Fact f : after) h.append(row(f, "muted"));
        h.append("</table>");
        if (due != null)
            h.append("<table class=\"due accent-bg\"><tr><td>").append(esc(due.label())).append("</td><td class=\"n amt\">")
                    .append(esc(due.value())).append("</td></tr></table>");
        h.append("</td></tr></table>");
        return h.toString();
    }

    private static String row(AccDocModels.Fact f, String cls) {
        return "<tr><td class=\"" + cls + "\">" + esc(f.label()) + "</td><td class=\"n\">" + esc(f.value()) + "</td></tr>";
    }

    /** A tinted panel with a heading and label/value rows, e.g. "How to pay". */
    public static String panel(String heading, List<AccDocModels.Fact> rows, String footnote) {
        StringBuilder h = new StringBuilder("<div class=\"panel accent-soft\"><div class=\"lbl accent-text\">").append(esc(heading)).append("</div>");
        h.append("<table class=\"kv\">");
        for (AccDocModels.Fact f : rows)
            h.append("<tr><td class=\"k\">").append(esc(f.label())).append("</td><td class=\"v\">").append(esc(f.value())).append("</td></tr>");
        h.append("</table>");
        if (!blank(footnote)) h.append("<div class=\"small mt4\">").append(esc(footnote)).append("</div>");
        h.append("</div>");
        return h.toString();
    }

    /** A tinted panel holding already built HTML. */
    public static String panelHtml(String heading, String innerHtml) {
        return "<div class=\"panel accent-soft\"><div class=\"lbl accent-text\">" + esc(heading) + "</div>" + (innerHtml == null ? "" : innerHtml) + "</div>";
    }

    /** Paragraphs of plain text; blank lines separate paragraphs, single newlines become line breaks. */
    public static String prose(String text) {
        if (blank(text)) return "";
        StringBuilder h = new StringBuilder();
        for (String para : text.trim().split("\\n\\s*\\n")) {
            h.append("<p>");
            String[] lines = para.split("\\n");
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) h.append("<br/>");
                h.append(esc(lines[i].trim()));
            }
            h.append("</p>");
        }
        return h.toString();
    }

    public static String note(String label, String text) {
        if (blank(text)) return "";
        return "<div class=\"note\"><div class=\"lbl\">" + esc(label) + "</div>" + prose(text) + "</div>";
    }

    // ── styles ────────────────────────────────────────────────────────────────

    private static final String EXTRA_ACCENT = """
            .grid thead th{border-bottom-color:#ACCENT;}
            .sec{border-bottom-color:#ACCENT;}
            .panel{border-left-color:#ACCENT;}
            .zebra td{background:#FCFDFE;}
            .meta td{border-top-color:#ACCENT;}
            """;

    static final String CSS = """
            @page {
              size: A4;
              margin: 14mm 17mm 18mm 17mm;
              @top-center { content: element(runhead); }
              @bottom-left { content: element(runfoot); }
              @bottom-right { content: "Page " counter(page) " of " counter(pages);
                              font-family: 'Liberation Sans', sans-serif; font-size: 7pt; color: #64748B; }
            }
            @page :first { @top-center { content: none; } }
            * { box-sizing: border-box; }
            body { font-family: 'Liberation Sans', sans-serif; font-size: 8.8pt; color: #1F2937; margin: 0; line-height: 1.42; }
            table { border-collapse: collapse; width: 100%; }
            td, th { vertical-align: top; padding: 0; }
            p { margin: 0 0 5pt 0; }
            .r { text-align: right; }
            .n { text-align: right; white-space: nowrap; }
            .muted { color: #64748B; }
            .small { font-size: 7.6pt; color: #64748B; }
            .mt4 { margin-top: 4pt; }
            .mt10 { margin-top: 10pt; }
            .b { font-weight: 700; }

            #run-head { position: running(runhead); width: 176mm; font-size: 7pt; color: #64748B; border-bottom: 0.5pt solid #E2E8F0; padding-bottom: 3pt; }
            #run-head td { padding: 0; }
            #run-foot { position: running(runfoot); width: 150mm; font-size: 7pt; color: #64748B; }
            .watermark { position: fixed; top: 105mm; left: 0; width: 176mm; text-align: center; font-size: 92pt; font-weight: 700;
                         color: #0F172A; opacity: 0.06; transform: rotate(-28deg); letter-spacing: 6pt; }

            .bar { height: 3.5pt; margin-bottom: 10pt; }
            .lh-l { width: 55%; vertical-align: middle; }
            .lh-r { text-align: right; font-size: 7.8pt; color: #475569; line-height: 1.5; vertical-align: top; }
            .lh-reg { margin-top: 4pt; color: #64748B; font-size: 7.2pt; }
            .logo { max-height: 46pt; max-width: 210pt; }
            .firm-big { font-size: 19pt; font-weight: 700; line-height: 1.15; }
            .firm-sm { font-size: 10pt; font-weight: 700; color: #0F172A; margin-top: 4pt; }

            .tb { margin-top: 12pt; }
            .doc-type { font-size: 22pt; font-weight: 700; letter-spacing: 0.5pt; line-height: 1.1; }
            .doc-no { font-size: 10pt; font-weight: 700; color: #0F172A; margin-top: 3pt; }
            .pill { display: inline-block; font-size: 7.5pt; font-weight: 700; letter-spacing: 0.8pt; padding: 3pt 9pt; border-radius: 9pt; }
            .pill-ok { background: #DCFCE7; color: #166534; }
            .pill-warn { background: #FEF3C7; color: #92400E; }
            .pill-bad { background: #FEE2E2; color: #991B1B; }
            .pill-neutral { background: #F1F5F9; color: #334155; }

            .meta { margin-top: 10pt; background: #F8FAFC; }
            .meta td { padding: 7pt 9pt 8pt 9pt; border-top: 2pt solid #1B3A6B; border-right: 1.5pt solid #FFFFFF; }
            .meta .v { font-size: 9.6pt; font-weight: 700; color: #0F172A; }
            .meta-em .v { color: #FFFFFF; font-size: 11pt; }
            .lbl { font-size: 6.6pt; letter-spacing: 0.9pt; text-transform: uppercase; color: #64748B; font-weight: 700; margin-bottom: 2.5pt; }
            .lbl-inv { color: #FFFFFF; opacity: 0.85; }

            .cards { margin-top: 10pt; }
            .card-cell { width: 49%; }
            .gap { width: 2%; }
            .card { border: 0.7pt solid #E2E8F0; padding: 8pt 10pt; }
            .party { font-size: 10pt; font-weight: 700; color: #0F172A; margin-bottom: 1pt; }
            .kv td { padding: 1.2pt 0; font-size: 8.2pt; }
            .kv td.k { color: #64748B; width: 38%; padding-right: 8pt; white-space: nowrap; }
            .kv td.v { font-weight: 700; color: #0F172A; }

            .sec { margin-top: 12pt; margin-bottom: 5pt; border-bottom: 1.2pt solid #1B3A6B; padding-bottom: 2pt; }
            .sec-t { font-size: 7.4pt; letter-spacing: 1pt; text-transform: uppercase; font-weight: 700; color: #0F172A; }

            .grid { margin-top: 4pt; -fs-table-paginate: paginate; }
            .grid th { font-size: 6.8pt; letter-spacing: 0.7pt; text-transform: uppercase; color: #475569; font-weight: 700;
                       padding: 5pt 6pt; border-bottom: 1.2pt solid #1B3A6B; text-align: left; }
            .grid th.n { text-align: right; }
            .grid td { padding: 5pt 6pt; border-bottom: 0.5pt solid #E2E8F0; }
            .grid tr { page-break-inside: avoid; }
            .grid .d { font-weight: 700; color: #0F172A; }
            .grid .s { color: #64748B; font-size: 7.6pt; margin-top: 1pt; }
            .grid tr.sub-total td { font-weight: 700; color: #0F172A; border-top: 0.9pt solid #94A3B8; background: #F8FAFC; }

            .tot-wrap { margin-top: 10pt; page-break-inside: avoid; }
            .tot-l { width: 54%; padding-right: 18pt; }
            .tot td { padding: 2.6pt 6pt; }
            .tot tr.grand td { border-top: 1.2pt solid #0F172A; padding-top: 5pt; font-size: 10.5pt; font-weight: 700; color: #0F172A; }
            .due { margin-top: 6pt; }
            .due td { padding: 8pt 10pt; font-weight: 700; vertical-align: middle; }
            .due .amt { font-size: 14pt; }

            .panel { padding: 9pt 11pt; border-left: 3pt solid #1B3A6B; page-break-inside: avoid; }
            .note { margin-top: 10pt; page-break-inside: avoid; }
            .note p { color: #334155; }

            .stamp { margin-top: 12pt; border: 1pt solid #E2E8F0; padding: 8pt 10pt; page-break-inside: avoid; }
            .sign td { padding-top: 24pt; }
            .keep { page-break-inside: avoid; }
            .rem td { padding: 1.5pt 0; font-size: 8.2pt; }
            .rem td.k { color: #64748B; width: 16%; }
            .rem td.v { font-weight: 700; color: #0F172A; width: 34%; }
            .sign .line { border-top: 0.8pt solid #0F172A; padding-top: 3pt; font-size: 7.6pt; color: #475569; }
            .cut { margin-top: 16pt; border-top: 1pt dashed #94A3B8; padding-top: 10pt; page-break-inside: avoid; }
            .ageing td { border: 0.6pt solid #E2E8F0; padding: 6pt 8pt; text-align: right; }
            .ageing td .lbl { text-align: right; }
            .ageing td.hl { background: #FEF2F2; }
            .letter p { margin: 0 0 6pt 0; font-size: 9.2pt; line-height: 1.5; color: #1F2937; }
            .letter h3 { font-size: 9.5pt; margin: 11pt 0 3pt 0; color: #0F172A; page-break-after: avoid; }
            .ok { color: #166534; }
            .bad { color: #991B1B; }
            """;
}
