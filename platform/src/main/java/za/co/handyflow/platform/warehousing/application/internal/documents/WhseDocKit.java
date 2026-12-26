package za.co.handyflow.platform.warehousing.application.internal.documents;

import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

/**
 * The building blocks of the Warehousing documents (client invoice, packing slip, dispatch manifest, stock statement and
 * package label): page, letterhead, title block, fact strip, address panels, section headings, stat tiles, chips, tables,
 * totals, payment panel, barcode and sign-off boxes. Same house style as the Supply Chain, Projects and Security
 * documents, so a tenant's paperwork looks like one set.
 *
 * <p>Pure Java and written for OpenHTMLtoPDF: CSS 2.1 with tables for layout, no flexbox, grid or CSS variables, only the
 * two embedded Liberation Sans weights (400 and 700, no italics) and no glyphs outside Latin-1 plus the dashes and the
 * rand sign's plain "R" (a tick is drawn as a box, never as U+2713). Every piece of text that reaches the page goes
 * through {@link #esc}; the only unescaped CSS is {@link DocumentBranding#css()} and the accent hex, both validated.
 *
 * <p>Status colours are fixed (RED means the same on every tenant's paperwork); only accent-* classes take the tenant's
 * colour.
 */
public final class WhseDocKit {

    private WhseDocKit() {}

    /** Tone of a chip, tile edge or cell: matches the CSS classes below. */
    public enum Tone { OK, WARN, BAD, INFO, NEUTRAL;
        String css() { return name().toLowerCase(); }
    }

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
                    // Control characters break the XML parser behind the PDF engine; keep tab and newline.
                    if (c < 0x20 && c != '\n' && c != '\t') continue;
                    b.append(c);
                }
            }
        }
        return b.toString();
    }

    public static boolean blank(String s) { return s == null || s.isBlank(); }

    public static String orDash(String s) { return blank(s) ? "—" : s; }

    /**
     * A short tamper check printed in the footer: the first 8 hex digits of SHA-256 over the parts that matter, as
     * {@code 7F3A-91C2}. A reprint of the same record gives the same value; any change to those parts gives another.
     */
    public static String fingerprint(Object... parts) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Object p : parts) {
                md.update(String.valueOf(p).getBytes(StandardCharsets.UTF_8));
                md.update((byte) 0x1F);
            }
            String hex = HexFormat.of().withUpperCase().formatHex(md.digest());
            return hex.substring(0, 4) + "-" + hex.substring(4, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ── page ──────────────────────────────────────────────────────────────────

    /**
     * A whole document. {@code runningTitle} is printed at the top of page 2 onwards; {@code footer} at the bottom left
     * of every page next to "Page X of Y"; {@code watermark} (DRAFT, VOID, …) faintly across every page when not blank.
     */
    public static String page(String title, DocumentBranding brand, boolean landscape, String runningTitle,
                              String footer, String watermark, String body) {
        StringBuilder h = new StringBuilder(16384);
        h.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"/><title>").append(esc(title)).append("</title>");
        h.append("<style>").append(landscape ? CSS.replace("size: A4;", "size: A4 landscape;")
                        .replace("WIDTHmm", "265mm").replace("FOOTmm", "235mm")
                        : CSS.replace("WIDTHmm", "178mm").replace("FOOTmm", "148mm"))
                .append("</style>");
        h.append("<style>").append(brand.css())
                .append(ACCENT.replace("#ACCENT", brand.accent()).replace("#SOFT", brand.accentSoft())).append("</style>");
        h.append("</head><body>");
        h.append("<div id=\"run-head\"><table><tr><td>").append(esc(brand.companyName())).append("</td><td class=\"r\">")
                .append(esc(runningTitle)).append("</td></tr></table></div>");
        h.append("<div id=\"run-foot\">").append(footer).append("</div>");
        if (!blank(watermark)) h.append("<div class=\"watermark").append(landscape ? " wm-land" : "")
                .append(watermark.length() > 9 ? " wm-long" : "").append("\">")
                .append(esc(watermark)).append("</div>");
        h.append("<div class=\"bar accent-bg\"></div>");
        h.append(body);
        h.append("</body></html>");
        return h.toString();
    }

    /** Footer: company identity line, then the document reference, issue time and fingerprint. Escaped here. */
    public static String footer(String companyLine, String reference, String issued, String fingerprint) {
        return "<div>" + esc(companyLine) + "</div><div class=\"issued\">" + esc(reference) + " · Issued " + esc(issued)
                + " · Fingerprint " + esc(fingerprint) + "</div>";
    }

    // ── letterhead and title ──────────────────────────────────────────────────

    /** Logo (or the company name in the accent colour) on the left; address and contact lines on the right. */
    public static String letterhead(DocumentBranding brand, WhseDocModels.Company co) {
        StringBuilder h = new StringBuilder();
        h.append("<table class=\"lh\"><tr><td class=\"lh-l\">");
        if (brand.hasLogo()) {
            h.append("<img class=\"logo\" src=\"").append(brand.logoDataUri()).append("\" alt=\"\"/>");
            h.append("<div class=\"co-sm\">").append(esc(co.name())).append("</div>");
        } else {
            h.append("<div class=\"co-big accent-text\">").append(esc(co.name())).append("</div>");
        }
        h.append("</td><td class=\"lh-r\">");
        for (String l : co.lines()) h.append("<div>").append(esc(l)).append("</div>");
        if (!blank(co.taxLine())) h.append("<div class=\"lh-reg\">").append(esc(co.taxLine())).append("</div>");
        h.append("</td></tr></table>");
        return h.toString();
    }

    /**
     * Document kind (small caps in the accent), the document's own title large, its number; chips and an optional
     * Code 128 barcode of {@code barcode} on the right, so the paper can be scanned back to its record.
     */
    public static String titleBlock(String kind, String title, String number, List<Chip> chips, String barcode) {
        StringBuilder h = new StringBuilder();
        h.append("<table class=\"tb\"><tr><td class=\"tb-l\">");
        h.append("<div class=\"kind accent-text\">").append(esc(kind)).append("</div>");
        h.append("<div class=\"doc-title\">").append(esc(title)).append("</div>");
        if (!blank(number)) h.append("<div class=\"doc-no\">").append(esc(number)).append("</div>");
        h.append("</td><td class=\"r tb-r\">");
        if (!chips.isEmpty()) {
            h.append("<div>");
            for (Chip c : chips) h.append(chip(c.text(), c.tone(), true)).append(" ");
            h.append("</div>");
        }
        h.append(barcode(barcode, 62, 9));
        h.append("</td></tr></table>");
        return h.toString();
    }

    /**
     * A Code 128 barcode with its text under it, at most {@code maxWidthMm} wide, or nothing when the text cannot be
     * printed at a width a hand scanner still reads.
     */
    public static String barcode(String data, double maxWidthMm, double heightMm) {
        String uri = Code128.dataUri(data, maxWidthMm);
        if (uri == null) return "";
        return "<div class=\"bc\"><img src=\"" + uri + "\" alt=\"\" style=\"width:" + mm(Code128.widthMm(data, maxWidthMm))
                + ";height:" + mm(heightMm) + "\"/><div class=\"bc-t\" style=\"margin-right:" + mm(Code128.quietMm(data, maxWidthMm)) + "\">" + esc(Code128.printable(data)) + "</div></div>";
    }

    private static String mm(double v) { return String.format(java.util.Locale.ROOT, "%.2fmm", v); }

    public record Chip(String text, Tone tone) {}

    public static String chip(String text, Tone tone, boolean large) {
        if (blank(text)) return "";
        return "<span class=\"chip" + (large ? " chip-lg" : "") + " tone-" + (tone == null ? "neutral" : tone.css()) + "\">"
                + esc(text) + "</span>";
    }

    /** A strip of labelled facts across the page. */
    public static String facts(List<WhseDocModels.Fact> facts) {
        if (facts.isEmpty()) return "";
        StringBuilder h = new StringBuilder("<table class=\"meta\"><tr>");
        for (WhseDocModels.Fact f : facts) {
            h.append("<td><div class=\"lbl\">").append(esc(f.label())).append("</div>");
            h.append("<div class=\"v\">").append(esc(orDash(f.value()))).append("</div></td>");
        }
        h.append("</tr></table>");
        return h.toString();
    }

    /** A numbered section heading with an optional note on the right. */
    public static String section(String number, String title, String aside) {
        return "<table class=\"sec\"><tr><td>" + (blank(number) ? "" : "<span class=\"sec-no accent-text\">" + esc(number) + "</span>")
                + "<span class=\"sec-t\">" + esc(title) + "</span></td><td class=\"r sec-aside\">" + esc(aside == null ? "" : aside)
                + "</td></tr></table>";
    }

    /** A row of stat tiles, each with a coloured left edge. */
    public static String tiles(List<WhseDocModels.Tile> tiles) {
        StringBuilder h = new StringBuilder("<table class=\"tiles\"><tr>");
        for (WhseDocModels.Tile t : tiles) {
            h.append("<td class=\"tile edge-").append(t.tone().css()).append("\"><div class=\"lbl\">").append(esc(t.label()))
                    .append("</div><div class=\"tile-v ink-").append(t.tone().css()).append("\">").append(esc(t.value())).append("</div>");
            if (!blank(t.sub())) h.append("<div class=\"tile-s\">").append(esc(t.sub())).append("</div>");
            h.append("</td>");
        }
        h.append("</tr></table>");
        return h.toString();
    }

    /** A titled row of sign-off boxes (line to sign on, role, name and date), kept on one page with its heading. */
    public static String signatures(String title, String declaration, List<WhseDocModels.Signatory> list) {
        StringBuilder h = new StringBuilder("<div class=\"keep\">");
        if (!blank(title)) h.append(section(null, title, null));
        if (!blank(declaration)) h.append("<div class=\"decl\">").append(esc(declaration)).append("</div>");
        h.append("<table class=\"sigs\"><tr>");
        String w = String.valueOf(100 / Math.max(1, list.size()));
        for (WhseDocModels.Signatory s : list) {
            h.append("<td style=\"width:").append(w).append("%\"><div class=\"sig-box\">");
            if (!blank(s.stamp())) h.append("<div class=\"sig-stamp\">").append(esc(s.stamp())).append("</div>");
            h.append("</div><div class=\"sig-role\">").append(esc(s.role())).append("</div>");
            h.append("<div class=\"sig-row\"><span class=\"k\">Name</span> <span class=\"b\">").append(esc(s.name() == null ? "" : s.name())).append("</span></div>");
            h.append("<div class=\"sig-row\"><span class=\"k\">Date</span> <span class=\"b\">").append(esc(s.date() == null ? "" : s.date())).append("</span></div>");
            h.append("</td>");
        }
        h.append("</tr></table></div>");
        return h.toString();
    }

    // ── commercial blocks ────────────────────────────────────────────────────

    /** Address panels side by side (Billed to, Deliver to, Dispatched from …): a small label, the name in bold, then lines. */
    public static String parties(List<WhseDocModels.Party> parties) {
        if (parties.isEmpty()) return "";
        StringBuilder h = new StringBuilder("<table class=\"parties\"><tr>");
        String w = String.valueOf(100 / parties.size());
        for (int i = 0; i < parties.size(); i++) {
            WhseDocModels.Party p = parties.get(i);
            h.append("<td style=\"width:").append(w).append("%\"").append(i == parties.size() - 1 ? " class=\"last\"" : "").append(">");
            h.append("<div class=\"lbl accent-text\">").append(esc(p.label())).append("</div>");
            h.append("<div class=\"pt-name\">").append(esc(orDash(p.name()))).append("</div>");
            for (String l : p.lines()) if (!blank(l)) h.append("<div class=\"pt-l\">").append(esc(l)).append("</div>");
            h.append("</td>");
        }
        h.append("</tr></table>");
        return h.toString();
    }

    /** One row of a totals block. {@code big} marks the grand total. */
    public record Sum(String label, String value, boolean big) {}

    /** A totals block on the right with an optional panel of notes on the left (both kept together on one page). */
    public static String totals(String leftHtml, List<Sum> rows) {
        StringBuilder h = new StringBuilder("<table class=\"tot keep\"><tr><td class=\"tot-l\">");
        h.append(leftHtml == null ? "" : leftHtml).append("</td><td class=\"tot-r\"><table class=\"kv\">");
        for (Sum r : rows) {
            String soft = r.big() ? " accent-soft" : "";
            h.append("<tr").append(r.big() ? " class=\"big\"" : "").append("><td class=\"k").append(soft).append("\">").append(esc(r.label()))
                    .append("</td><td class=\"v").append(soft).append("\">").append(esc(r.value())).append("</td></tr>");
        }
        h.append("</table></td></tr></table>");
        return h.toString();
    }

    /** A tinted panel with a large figure and labelled details beside it (the amount due). */
    public static String hero(String label, String value, String sub, List<WhseDocModels.Fact> details) {
        StringBuilder h = new StringBuilder("<table class=\"hero accent-soft keep\"><tr><td class=\"hero-l\">");
        h.append("<div class=\"lbl\">").append(esc(label)).append("</div><div class=\"hero-v accent-text\">").append(esc(value)).append("</div>");
        if (!blank(sub)) h.append("<div class=\"tile-s\">").append(esc(sub)).append("</div>");
        h.append("</td><td class=\"hero-r\">");
        if (!details.isEmpty()) {
            h.append("<table class=\"kv\">");
            for (WhseDocModels.Fact f : details) h.append("<tr><td class=\"k\">").append(esc(f.label())).append("</td><td class=\"v\">")
                    .append(esc(orDash(f.value()))).append("</td></tr>");
            h.append("</table>");
        }
        h.append("</td></tr></table>");
        return h.toString();
    }

    /** A bordered panel of labelled details with a heading, for bank details. */
    public static String payPanel(String title, List<WhseDocModels.Fact> details, String note) {
        StringBuilder h = new StringBuilder("<div class=\"pay accent-line\"><div class=\"pay-t accent-text\">").append(esc(title)).append("</div>");
        if (!details.isEmpty()) {
            h.append("<table class=\"pay-kv\">");
            for (WhseDocModels.Fact f : details) h.append("<tr><td class=\"k\">").append(esc(f.label())).append("</td><td class=\"v\">")
                    .append(esc(orDash(f.value()))).append("</td></tr>");
            h.append("</table>");
        }
        if (!blank(note)) h.append("<div class=\"pay-n\">").append(esc(note)).append("</div>");
        return h.append("</div>").toString();
    }

    /** A note panel with a bold title, for a cancellation, handling care or missing details. */
    public static String notice(Tone tone, String title, String bodyHtml) {
        return "<div class=\"notice notice-" + tone.css() + " keep\"><div class=\"b\">" + esc(title) + "</div>" + (bodyHtml == null ? "" : bodyHtml) + "</div>";
    }

    /** An empty box to tick by hand on a printed copy. */
    public static String tickBox() { return "<span class=\"tick\"></span>"; }

    // ── styles ────────────────────────────────────────────────────────────────

    private static final String ACCENT = """
            .grid th{border-bottom-color:#ACCENT;}
            .meta td{border-top-color:#ACCENT;}
            .pay{border-top-color:#ACCENT;}
            .grid tr.grp td{background:#SOFT;}
            """;

    static final String CSS = """
            @page {
              size: A4;
              margin: 14mm 16mm 19mm 16mm;
              @top-center { content: element(runhead); }
              @bottom-left { content: element(runfoot); width: FOOTmm; }
              @bottom-right { content: "Page " counter(page) " of " counter(pages); width: 28mm; white-space: nowrap;
                              font-family: 'Liberation Sans', sans-serif; font-size: 7pt; color: #64748B; }
            }
            @page :first { @top-center { content: none; } }
            * { box-sizing: border-box; }
            body { font-family: 'Liberation Sans', sans-serif; font-size: 8.6pt; color: #1F2937; margin: 0; line-height: 1.42; }
            table { border-collapse: collapse; width: 100%; }
            td, th { vertical-align: top; padding: 0; }
            p { margin: 0 0 5pt 0; }
            .r { text-align: right; }
            .n { text-align: right; white-space: nowrap; }
            .c { text-align: center; }
            .muted { color: #64748B; }
            .small { font-size: 7.4pt; color: #64748B; }
            .b { font-weight: 700; color: #0F172A; }
            .nowrap { white-space: nowrap; }
            .keep { page-break-inside: avoid; }

            #run-head { position: running(runhead); width: WIDTHmm; font-size: 7pt; color: #64748B; border-bottom: 0.5pt solid #E2E8F0; padding-bottom: 3pt; }
            #run-foot { position: running(runfoot); width: FOOTmm; font-size: 6.8pt; color: #64748B; line-height: 1.35; }
            #run-foot .issued { color: #94A3B8; }
            .watermark { position: fixed; top: 108mm; left: 0; width: 178mm; text-align: center; font-size: 96pt; font-weight: 700;
                         color: #0F172A; opacity: 0.06; transform: rotate(-28deg); letter-spacing: 6pt; }
            .wm-land { top: 70mm; width: 265mm; }
            .wm-long { font-size: 54pt; letter-spacing: 3pt; top: 118mm; white-space: nowrap; }

            .bar { height: 3.5pt; margin-bottom: 9pt; }
            .lh-l { width: 55%; vertical-align: middle; }
            .lh-r { text-align: right; font-size: 7.6pt; color: #475569; line-height: 1.5; }
            .lh-reg { margin-top: 3pt; color: #64748B; font-size: 7.2pt; }
            .logo { max-height: 44pt; max-width: 200pt; }
            .co-big { font-size: 18pt; font-weight: 700; line-height: 1.15; }
            .co-sm { font-size: 9.5pt; font-weight: 700; color: #0F172A; margin-top: 4pt; }

            .tb { margin-top: 9pt; }
            .tb-l { width: 62%; }
            .kind { font-size: 7.4pt; font-weight: 700; letter-spacing: 1.6pt; text-transform: uppercase; }
            .doc-title { font-size: 19pt; font-weight: 700; color: #0F172A; line-height: 1.15; margin-top: 2pt; }
            .doc-no { font-size: 9.4pt; font-weight: 700; color: #475569; margin-top: 3pt; }

            .chip { display: inline-block; padding: 1.6pt 6pt; border-radius: 8pt; font-size: 6.8pt; font-weight: 700;
                    letter-spacing: 0.5pt; text-transform: uppercase; white-space: nowrap; }
            .chip-lg { font-size: 7.6pt; padding: 3pt 9pt; border-radius: 10pt; }
            .tone-ok      { background: #E3F4E8; color: #166534; }
            .tone-warn    { background: #FDF1D6; color: #8A4B08; }
            .tone-bad     { background: #FCE4E2; color: #B42318; }
            .tone-info    { background: #E4EEF9; color: #1E4E8C; }
            .tone-neutral { background: #EEF2F6; color: #475569; }
            .ink-ok { color: #166534; } .ink-warn { color: #8A4B08; } .ink-bad { color: #B42318; }
            .ink-info { color: #1E4E8C; } .ink-neutral { color: #0F172A; }

            .meta { margin-top: 9pt; background: #F8FAFC; }
            .meta td { padding: 7pt 9pt 8pt 9pt; border-top: 2pt solid #1B3A6B; border-right: 1.5pt solid #FFFFFF; }
            .meta .v { font-size: 9.2pt; font-weight: 700; color: #0F172A; }
            .lbl { font-size: 6.5pt; letter-spacing: 0.9pt; text-transform: uppercase; color: #64748B; font-weight: 700; margin-bottom: 2pt; }


            .sec { margin-top: 12pt; margin-bottom: 4pt; border-bottom: 0.8pt solid #CBD5E1; page-break-after: avoid; }
            .sec td { padding-bottom: 3pt; vertical-align: bottom; }
            .sec-no { font-size: 7.4pt; font-weight: 700; letter-spacing: 1pt; margin-right: 7pt; }
            .sec-t { font-size: 7.6pt; letter-spacing: 1.2pt; text-transform: uppercase; font-weight: 700; color: #0F172A; }
            .sec-aside { font-size: 7.2pt; color: #64748B; }

            .tiles { margin-top: 8pt; border-collapse: separate; border-spacing: 0; }
            .tile { padding: 8pt 10pt; background: #F8FAFC; border-right: 4pt solid #FFFFFF; }
            .tile-v { font-size: 16pt; font-weight: 700; line-height: 1.1; margin-top: 1pt; }
            .tile-s { font-size: 7pt; color: #64748B; margin-top: 2pt; }
            .edge-ok { border-left: 2.6pt solid #22A050; } .edge-warn { border-left: 2.6pt solid #E0A021; }
            .edge-bad { border-left: 2.6pt solid #D92D20; } .edge-info { border-left: 2.6pt solid #3B7BD0; }
            .edge-neutral { border-left: 2.6pt solid #94A3B8; }

            .grid { margin-top: 4pt; -fs-table-paginate: paginate; }
            .grid thead { display: table-header-group; }
            .grid th { font-size: 6.5pt; letter-spacing: 0.7pt; text-transform: uppercase; color: #475569; font-weight: 700;
                       padding: 5pt 5pt; border-bottom: 1.2pt solid #1B3A6B; text-align: left; vertical-align: bottom; }
            .grid th.n { text-align: right; } .grid th.c { text-align: center; }
            .grid td { padding: 5pt 5pt; border-bottom: 0.5pt solid #E2E8F0; }
            .grid tr { page-break-inside: avoid; }
            .grid tr.sub, .grid tr.grp { page-break-after: avoid; }
            .grid .d { font-weight: 700; color: #0F172A; }
            .grid .s { color: #64748B; font-size: 7.4pt; margin-top: 1pt; }
            .grid tr.grp td { font-size: 6.8pt; font-weight: 700; letter-spacing: 0.9pt; text-transform: uppercase; color: #334155;
                              padding: 4pt 5pt; border-bottom: 0.5pt solid #CBD5E1; }
            .grid tr.total td { border-top: 1.2pt solid #0F172A; border-bottom: none; font-weight: 700; color: #0F172A; padding-top: 6pt; font-size: 9.4pt; }
            .grid tr.zebra td { background: #FCFDFE; }
            .late { color: #B42318; font-weight: 700; }

            .none { color: #64748B; padding: 2pt 0; }
            .kv td { padding: 2pt 0; }
            .kv td.k { color: #64748B; width: 42%; padding-right: 8pt; }
            .kv td.v { font-weight: 700; color: #0F172A; text-align: right; white-space: nowrap; }
            .kv tr.big td { border-top: 1.2pt solid #0F172A; padding-top: 5pt; font-size: 10.5pt; }


            .tick { display: inline-block; width: 9pt; height: 9pt; border: 0.8pt solid #475569; }

            .decl { font-size: 7.8pt; color: #334155; margin-top: 4pt; }
            .sigs { margin-top: 6pt; }
            .sigs td { padding: 0 16pt 0 0; }
            .sig-box { height: 30pt; border-bottom: 0.8pt solid #0F172A; position: relative; }
            .sig-stamp { padding-top: 15pt; font-size: 7.4pt; color: #166534; font-weight: 700; }
            .sig-role { font-size: 6.6pt; letter-spacing: 0.8pt; text-transform: uppercase; color: #475569; font-weight: 700; margin-top: 3pt; }
            .sig-row { font-size: 7.6pt; margin-top: 3pt; border-bottom: 0.5pt dotted #CBD5E1; padding-bottom: 2pt; }
            .sig-row .k { color: #64748B; display: inline-block; width: 28pt; }
            .foot-note { margin-top: 6pt; font-size: 7pt; color: #64748B; }

            .parties { margin-top: 10pt; border-collapse: separate; border-spacing: 0; }
            .parties td { padding: 8pt 10pt 8pt 0; border-top: 0.8pt solid #CBD5E1; }
            .parties td + td { padding-left: 10pt; border-left: 0.5pt solid #E2E8F0; }
            .pt-name { font-size: 9.6pt; font-weight: 700; color: #0F172A; margin-bottom: 1pt; }
            .pt-l { color: #334155; font-size: 8pt; }

            .tot { margin-top: 2pt; }
            .tot-l { width: 54%; padding: 8pt 18pt 0 0; font-size: 7.8pt; color: #475569; }
            .tot-r { width: 46%; padding-top: 4pt; }
            .tot .kv td { padding: 3pt 6pt; }
            .tot .kv td.k { width: 55%; }
            .tot .kv tr.big td { font-size: 11pt; padding: 6pt 6pt; }


            .hero { margin-top: 10pt; }
            .hero td { padding: 11pt 14pt; vertical-align: middle; }
            .hero-l { width: 46%; }
            .hero-v { font-size: 24pt; font-weight: 700; line-height: 1.1; margin-top: 2pt; }
            .hero-r .kv td { padding: 2pt 0; }

            .notice { margin-top: 10pt; padding: 8pt 11pt; border-left: 3pt solid #94A3B8; background: #F8FAFC; }
            .notice-bad { border-left-color: #D92D20; background: #FEF3F2; }
            .notice-warn { border-left-color: #E0A021; background: #FFFAEB; }
            .notice-info { border-left-color: #3B7BD0; background: #EFF5FC; }
            .notice p { margin: 3pt 0 0 0; }
            .grid td.dim { color: #94A3B8; }
            .grid tr.held td { background: #FFFCF3; }
            .grid tr.sub td { border-bottom: 0.8pt solid #CBD5E1; font-weight: 700; color: #0F172A; background: #F8FAFC; }

            .tb-r { vertical-align: bottom; }
            .bc { margin-top: 5pt; text-align: right; }
            .bc img { display: inline-block; }
            .bc-t { font-size: 7pt; letter-spacing: 1pt; color: #475569; margin-top: 1.5pt; }

            .pay { padding: 8pt 11pt 9pt 11pt; background: #F8FAFC; border-top: 2pt solid #1B3A6B; }
            .pay-t { font-size: 7.4pt; font-weight: 700; letter-spacing: 1pt; text-transform: uppercase; margin-bottom: 4pt; }
            .pay-kv td { padding: 1.8pt 0; font-size: 8.2pt; }
            .pay-kv td.k { width: 42%; color: #64748B; }
            .pay-kv td.v { font-weight: 700; color: #0F172A; }
            .pay-n { font-size: 7.2pt; color: #64748B; margin-top: 5pt; }

            .rcv td { padding: 5pt 9pt; border: 0.6pt solid #CBD5E1; height: 26pt; }
            .rcv .opt { font-size: 8pt; color: #1F2937; margin-top: 3pt; }
            .grid.tight td { padding-top: 3pt; padding-bottom: 3pt; }
            .duo td { width: 50%; }
            .duo td + td { padding-left: 8pt; }
            .exp { font-size: 7.2pt; font-weight: 400; color: #64748B; white-space: nowrap; }
            .slip .sec { margin-top: 8pt; margin-bottom: 2pt; }
            .slip .grid.tight th { padding-top: 3pt; padding-bottom: 3pt; }
            .signs-tight .sig-box { height: 20pt; }
            .signs-tight .sigs { margin-top: 0; }
            .signs-tight .sig-row { margin-top: 1.5pt; padding-bottom: 1pt; }
            .sign-cell { border-left: 0.5pt solid #E2E8F0; }
                        """;
}
