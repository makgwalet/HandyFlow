package za.co.handyflow.platform.security.application.internal.documents;

import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Chip;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Company;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Fact;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Share;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Step;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Tile;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * The shared look of every Security document: classification band, letterhead, title block, fact strip, stat tiles,
 * numbered sections, tables, bars, timeline, call-outs, sign-off boxes, watermark, running header and footer.
 *
 * <p>Pure Java, written for OpenHTMLtoPDF: CSS 2.1 with tables for layout (no flexbox, grid or CSS variables), and only
 * the two embedded Liberation Sans weights (400 and 700; no italics, no symbols outside Latin-1). Every piece of text that
 * reaches the page goes through {@link #esc}. Methods that return HTML return safe HTML; the only unescaped CSS is
 * {@link DocumentBranding#css()} and the accent hex, both validated by {@code DocumentBranding}.
 */
public final class SecDocKit {

    private SecDocKit() {}

    // \u2500\u2500 escaping and small helpers \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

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
                    // Control characters break the XML parser; keep tab and newline.
                    if (c < 0x20 && c != '\n' && c != '\t') continue;
                    b.append(c);
                }
            }
        }
        return b.toString();
    }

    public static boolean blank(String s) { return s == null || s.isBlank(); }

    /** The value, or an en dash when there is nothing to show. */
    public static String orDash(String s) { return blank(s) ? "\u2013" : s; }

    /** IN_PROGRESS \u2192 "In progress"; null \u2192 "". */
    public static String human(String code) {
        if (blank(code)) return "";
        String s = code.trim().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** First 16 hex characters of the SHA-256 of the text, in four groups: "1A2B 3C4D 5E6F 7A8B". */
    public static String fingerprint(String text) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().withUpperCase().formatHex(d).substring(0, 16);
            return hex.substring(0, 4) + " " + hex.substring(4, 8) + " " + hex.substring(8, 12) + " " + hex.substring(12, 16);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    // \u2500\u2500 page \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

    /**
     * How a document is laid out around its body.
     *
     * @param title          browser and PDF title
     * @param landscape      A4 landscape instead of portrait
     * @param classification marking printed in the band on page 1 and in every footer (CONFIDENTIAL, RESTRICTED); blank for none
     * @param classTone      critical (red) or ink (near black)
     * @param runningTitle   right side of the running header from page 2
     * @param reference      document reference, printed in the footer
     * @param issued         issue time already formatted in the company's zone
     * @param watermark      DRAFT, LOST and the like, faint across every page; blank for none
     * @param footerNote     an extra short line in the footer (blank for none)
     */
    public record Page(String title, boolean landscape, String classification, String classTone, String runningTitle,
                       String reference, String issued, String watermark, String footerNote) {}

    /**
     * A whole document. The footer carries the company, reference, issue time and a fingerprint of the body, so a printed
     * copy can be matched to the original; page X of Y sits on the right.
     */
    public static String page(Page p, DocumentBranding brand, String body) {
        String fp = fingerprint(body);
        String width = p.landscape() ? "265mm" : "178mm";
        String footWidth = p.landscape() ? "235mm" : "148mm";
        StringBuilder h = new StringBuilder(body.length() + 12_000);
        h.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"/><title>").append(esc(p.title())).append("</title>");
        h.append("<style>").append(CSS.replace("#PAGE_SIZE", p.landscape() ? "A4 landscape" : "A4").replace("#RUN_W", width).replace("#FOOT_W", footWidth))
                .append("</style>");
        h.append("<style>").append(brand.css())
                .append(ACCENT_CSS.replace("#ACCENT", brand.accent()).replace("#SOFT", brand.accentSoft())).append("</style>");
        h.append("</head><body>");

        h.append("<div id=\"run-head\"><table><tr><td>").append(esc(brand.companyName()));
        if (!blank(p.classification())) h.append(" &#183; <span class=\"b\">").append(esc(p.classification())).append("</span>");
        h.append("</td><td class=\"r\">").append(esc(p.runningTitle())).append("</td></tr></table></div>");

        h.append("<div id=\"run-foot\"><table><tr><td class=\"rf-l\">");
        if (!blank(p.classification())) h.append("<span class=\"b\">").append(esc(p.classification())).append("</span> &#183; ");
        h.append(esc(brand.companyName()));
        if (!blank(p.reference())) h.append(" &#183; Ref ").append(esc(p.reference()));
        if (!blank(p.issued())) h.append(" &#183; Issued ").append(esc(p.issued()));
        h.append("<br/>Document fingerprint ").append(fp);
        if (!blank(p.footerNote())) h.append(" &#183; ").append(esc(p.footerNote()));
        h.append("</td></tr></table></div>");

        if (!blank(p.watermark())) h.append("<div class=\"watermark\">").append(esc(p.watermark())).append("</div>");

        if (!blank(p.classification())) {
            h.append("<div class=\"cls ").append("critical".equals(p.classTone()) ? "cls-red" : "cls-ink").append("\">")
                    .append(esc(p.classification())).append("</div>");
        } else {
            h.append("<div class=\"bar accent-bg\"></div>");
        }
        h.append(body);
        h.append("</body></html>");
        return h.toString();
    }

    // \u2500\u2500 letterhead and title \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

    /** Logo (or the company name in the accent colour) on the left; address, contact and registration lines on the right. */
    public static String letterhead(DocumentBranding brand, Company c) {
        StringBuilder h = new StringBuilder("<table class=\"lh\"><tr><td class=\"lh-l\">");
        if (brand.hasLogo()) {
            h.append("<img class=\"logo\" src=\"").append(brand.logoDataUri()).append("\" alt=\"\"/>");
            h.append("<div class=\"co-sm\">").append(esc(c.name())).append("</div>");
        } else {
            h.append("<div class=\"co-big accent-text\">").append(esc(c.name())).append("</div>");
        }
        h.append("</td><td class=\"lh-r\">");
        for (String l : c.addressLines()) h.append("<div>").append(esc(l)).append("</div>");
        for (String l : c.contactLines()) h.append("<div>").append(esc(l)).append("</div>");
        if (!c.registrationLines().isEmpty()) {
            h.append("<div class=\"lh-reg\">");
            for (String l : c.registrationLines()) h.append("<div>").append(esc(l)).append("</div>");
            h.append("</div>");
        }
        h.append("</td></tr></table>");
        return h.toString();
    }

    /** Kind in small capitals, the title large under it, the reference under that; chips on the right. */
    public static String titleBlock(String kind, String title, String reference, List<Chip> chips) {
        StringBuilder h = new StringBuilder("<table class=\"tb\"><tr><td class=\"tb-l\">");
        h.append("<div class=\"kind accent-text\">").append(esc(kind)).append("</div>");
        h.append("<div class=\"title\">").append(esc(title)).append("</div>");
        if (!blank(reference)) h.append("<div class=\"ref\">").append(esc(reference)).append("</div>");
        h.append("</td><td class=\"tb-r\">");
        if (chips != null) for (Chip c : chips) if (c != null && !blank(c.text())) h.append(chip(c.text(), c.tone())).append(" ");
        h.append("</td></tr></table>");
        return h.toString();
    }

    public static String chip(String text, String tone) {
        return "<span class=\"chip " + toneClass(tone) + "\">" + esc(text) + "</span>";
    }

    static String toneClass(String tone) {
        return switch (tone == null ? "neutral" : tone) {
            case "ok" -> "t-ok";
            case "warn" -> "t-warn";
            case "bad" -> "t-bad";
            case "critical" -> "t-crit";
            case "info" -> "t-info";
            case "accent" -> "accent-bg";
            default -> "t-neutral";
        };
    }

    /** A strip of labelled facts across the page, in one row. */
    public static String facts(List<Fact> facts) {
        if (facts == null || facts.isEmpty()) return "";
        StringBuilder h = new StringBuilder("<table class=\"facts\"><tr>");
        int w = 100 / facts.size();
        for (Fact f : facts) {
            h.append("<td style=\"width:").append(w).append("%\"><div class=\"lbl\">").append(esc(f.label())).append("</div>")
                    .append("<div class=\"fv\">").append(esc(orDash(f.value()))).append("</div></td>");
        }
        h.append("</tr></table>");
        return h.toString();
    }

    /** Headline numbers, each with a coloured left edge. Up to six in a row. */
    public static String tiles(List<Tile> tiles) {
        if (tiles == null || tiles.isEmpty()) return "";
        StringBuilder h = new StringBuilder("<table class=\"tiles\"><tr>");
        int w = 100 / tiles.size();
        for (int i = 0; i < tiles.size(); i++) {
            Tile t = tiles.get(i);
            if (i > 0) h.append("<td class=\"tgap\"></td>");
            h.append("<td class=\"tile e-").append(edge(t.tone())).append("\" style=\"width:").append(w).append("%\">")
                    .append("<div class=\"lbl\">").append(esc(t.label())).append("</div>")
                    .append("<div class=\"tv\">").append(esc(t.value())).append("</div>");
            if (!blank(t.sub())) h.append("<div class=\"ts\">").append(esc(t.sub())).append("</div>");
            h.append("</td>");
        }
        h.append("</tr></table>");
        return h.toString();
    }

    private static String edge(String tone) {
        return switch (tone == null ? "accent" : tone) {
            case "ok", "warn", "bad", "critical", "info", "neutral" -> tone;
            default -> "accent";
        };
    }

    /** A numbered section heading: "2  Timeline". */
    public static String section(int number, String title) {
        return "<div class=\"sec\"><table><tr><td class=\"sec-n accent-bg\">" + number + "</td><td class=\"sec-t\">" + esc(title)
                + "</td></tr></table></div>";
    }

    /** Label and value pairs in two columns of pairs. */
    public static String kv(List<Fact> facts) {
        StringBuilder h = new StringBuilder("<table class=\"kv\">");
        for (int i = 0; i < facts.size(); i += 2) {
            h.append("<tr>");
            for (int j = i; j < i + 2; j++) {
                if (j < facts.size()) {
                    Fact f = facts.get(j);
                    h.append("<td class=\"k\">").append(esc(f.label())).append("</td><td class=\"v\">").append(esc(orDash(f.value()))).append("</td>");
                } else {
                    h.append("<td class=\"k\"></td><td class=\"v\"></td>");
                }
            }
            h.append("</tr>");
        }
        h.append("</table>");
        return h.toString();
    }

    // \u2500\u2500 tables \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

    /** A table cell holding plain text (escaped here). */
    public static String t(String text) { return esc(orDash(text)); }

    /** A table cell with a bold first line and a muted second line. */
    public static String two(String main, String sub) {
        String m = "<div class=\"d\">" + esc(orDash(main)) + "</div>";
        return blank(sub) ? m : m + "<div class=\"s\">" + esc(sub) + "</div>";
    }

    /**
     * A data table with a repeating header. {@code cells} are SAFE HTML (build them with {@link #t}, {@link #two},
     * {@link #chip}, {@link #bar}); {@code widths} are percentages; {@code right[i]} right-aligns a column.
     * {@code rowTone} may tint a row (bad, warn) or be null.
     */
    public static String table(List<String> heads, int[] widths, boolean[] right, List<List<String>> cells, List<String> rowTone) {
        StringBuilder h = new StringBuilder("<table class=\"grid\"><thead><tr>");
        for (int i = 0; i < heads.size(); i++)
            h.append("<th style=\"width:").append(widths[i]).append("%\"").append(right[i] ? " class=\"n\"" : "").append(">")
                    .append(esc(heads.get(i))).append("</th>");
        h.append("</tr></thead><tbody>");
        for (int r = 0; r < cells.size(); r++) {
            String tone = rowTone == null || r >= rowTone.size() ? null : rowTone.get(r);
            String cls = "bad".equals(tone) ? "row-bad" : "warn".equals(tone) ? "row-warn" : "total".equals(tone) ? "row-total"
                    : (r % 2 == 1 ? "zebra" : "");
            h.append("<tr").append(cls.isEmpty() ? "" : " class=\"" + cls + "\"").append(">");
            List<String> row = cells.get(r);
            for (int c = 0; c < row.size(); c++)
                h.append("<td").append(right[c] ? " class=\"n\"" : "").append(">").append(row.get(c) == null ? "" : row.get(c)).append("</td>");
            h.append("</tr>");
        }
        h.append("</tbody></table>");
        return h.toString();
    }

    /** A thin horizontal bar, {@code pct} 0\u2013100. */
    public static String bar(double pct, String tone) {
        double p = Double.isNaN(pct) ? 0 : Math.max(0, Math.min(100, pct));
        String w = String.format(Locale.ROOT, "%.1f", p);
        return "<div class=\"bar-bg\"><div class=\"bar-fg f-" + edge(tone) + "\" style=\"width:" + w + "%\"></div></div>";
    }

    /** A labelled breakdown: one row per share with count, percentage and bar. */
    public static String shares(List<Share> shares) {
        long total = shares.stream().mapToLong(Share::count).sum();
        StringBuilder h = new StringBuilder("<table class=\"shares\">");
        for (Share s : shares) {
            double pct = total == 0 ? 0 : 100.0 * s.count() / total;
            h.append("<tr><td class=\"sh-l\">").append(chip(s.label(), s.tone())).append("</td>")
                    .append("<td class=\"sh-b\">").append(bar(pct, s.tone())).append("</td>")
                    .append("<td class=\"sh-n\">").append(s.count()).append("</td>")
                    .append("<td class=\"sh-p\">").append(String.format(Locale.ROOT, "%.0f%%", pct)).append("</td></tr>");
        }
        h.append("</table>");
        return h.toString();
    }

    /** A vertical timeline: time on the left, a dot on a rule, then what happened, by whom and any note. */
    public static String timeline(List<Step> steps) {
        StringBuilder h = new StringBuilder("<table class=\"tl\">");
        for (int i = 0; i < steps.size(); i++) {
            Step s = steps.get(i);
            boolean last = i == steps.size() - 1;
            h.append("<tr><td class=\"tl-at\">").append(esc(s.at())).append("</td>")
                    .append("<td class=\"tl-rail").append(last ? " tl-last" : "").append("\"><div class=\"dot d-").append(edge(s.tone())).append("\"></div></td>")
                    .append("<td class=\"tl-body\"><div class=\"d\">").append(esc(s.what())).append("</div>");
            if (!blank(s.by())) h.append("<div class=\"s\">by ").append(esc(s.by())).append("</div>");
            if (!blank(s.note())) h.append("<div class=\"tl-note\">").append(prose(s.note())).append("</div>");
            h.append("</td></tr>");
        }
        h.append("</table>");
        return h.toString();
    }

    /** A boxed message. tone: ok, warn, bad, info. */
    public static String callout(String tone, String heading, String text) {
        return "<div class=\"call c-" + edge(tone) + "\"><div class=\"call-h\">" + esc(heading) + "</div>" + prose(text) + "</div>";
    }

    /** A boxed message whose body is already safe HTML. */
    public static String calloutHtml(String tone, String heading, String html) {
        return "<div class=\"call c-" + edge(tone) + "\"><div class=\"call-h\">" + esc(heading) + "</div>" + html + "</div>";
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

    /** A row of chips with counts: "Visitor 11", "Delivery 8". */
    public static String chipRow(List<Share> items) {
        StringBuilder h = new StringBuilder("<div class=\"chiprow\">");
        for (Share s : items) h.append(chip(s.label() + "  " + s.count(), s.tone())).append(" ");
        return h.append("</div>").toString();
    }

    /** A muted line of text. */
    public static String muted(String text) { return "<p class=\"muted\">" + esc(text) + "</p>"; }

    /** Boxes to sign by hand: one per role, each with name, signature and date lines. */
    public static String signOff(List<String> roles) {
        StringBuilder h = new StringBuilder("<table class=\"sign\"><tr>");
        int w = 100 / roles.size();
        for (int i = 0; i < roles.size(); i++) {
            if (i > 0) h.append("<td class=\"sgap\"></td>");
            h.append("<td class=\"sbox\" style=\"width:").append(w).append("%\"><div class=\"lbl\">").append(esc(roles.get(i))).append("</div>")
                    .append("<table class=\"slines\"><tr><td>Name</td></tr><tr><td>Signature</td></tr><tr><td>Date</td></tr></table></td>");
        }
        h.append("</tr></table>");
        return h.toString();
    }

    /** Keeps a block on one page. */
    public static String keep(String html) { return "<div class=\"keep\">" + html + "</div>"; }

    // \u2500\u2500 styles \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

    private static final String ACCENT_CSS = """
            .grid thead th{border-bottom-color:#ACCENT;}
            .tile.e-accent{border-left-color:#ACCENT;}
            .bar-fg.f-accent{background:#ACCENT;}
            .dot.d-accent{border-color:#ACCENT;}
            .facts td{border-top-color:#ACCENT;}
            .label-top{background:#ACCENT;}
            .lnum{border-color:#ACCENT;color:#ACCENT;}
            .soft{background:#SOFT;}
            """;

    static final String CSS = """
            @page {
              size: #PAGE_SIZE;
              margin: 15mm 16mm 20mm 16mm;
              @top-center { content: element(runhead); }
              @bottom-left { content: element(runfoot); }
              @bottom-right { content: "Page " counter(page) " of " counter(pages);
                              font-family: 'Liberation Sans', sans-serif; font-size: 7pt; color: #64748B; vertical-align: top; padding-top: 4pt; white-space: nowrap; }
            }
            @page :first { @top-center { content: none; } }
            * { box-sizing: border-box; }
            body { font-family: 'Liberation Sans', sans-serif; font-size: 8.8pt; color: #1F2937; margin: 0; line-height: 1.42; }
            table { border-collapse: collapse; width: 100%; }
            td, th { vertical-align: top; padding: 0; }
            p { margin: 0 0 5pt 0; }
            .r { text-align: right; }
            .n { text-align: right; white-space: nowrap; }
            .b { font-weight: 700; }
            .muted { color: #64748B; }
            .small { font-size: 7.6pt; color: #64748B; }
            .keep { page-break-inside: avoid; }

            #run-head { position: running(runhead); width: #RUN_W; font-size: 7pt; color: #64748B; border-bottom: 0.5pt solid #E2E8F0; padding-bottom: 3pt; }
            #run-foot { position: running(runfoot); width: #FOOT_W; font-size: 6.8pt; color: #64748B; line-height: 1.45;
                        border-top: 0.5pt solid #E2E8F0; padding-top: 4pt; }
            .watermark { position: fixed; top: 95mm; left: 0; width: #RUN_W; text-align: center; font-size: 88pt; font-weight: 700;
                         color: #991B1B; opacity: 0.07; transform: rotate(-28deg); letter-spacing: 6pt; }

            .bar { height: 4pt; margin-bottom: 10pt; }
            .cls { font-size: 7pt; font-weight: 700; letter-spacing: 2.4pt; text-align: center; padding: 3.5pt 0; margin-bottom: 10pt; color: #FFFFFF; }
            .cls-ink { background: #0B1220; }
            .cls-red { background: #991B1B; }

            .lh-l { width: 56%; vertical-align: middle; }
            .lh-r { text-align: right; font-size: 7.6pt; color: #475569; line-height: 1.5; }
            .lh-reg { margin-top: 3pt; color: #64748B; font-size: 7pt; }
            .logo { max-height: 44pt; max-width: 200pt; }
            .co-big { font-size: 17pt; font-weight: 700; line-height: 1.15; }
            .co-sm { font-size: 9.5pt; font-weight: 700; color: #0B1220; margin-top: 4pt; }

            .tb { margin-top: 12pt; border-top: 0.6pt solid #E2E8F0; padding-top: 0; }
            .tb-l { padding-top: 9pt; }
            .tb-r { text-align: right; vertical-align: bottom; width: 38%; padding-bottom: 2pt; }
            .kind { font-size: 7.4pt; font-weight: 700; letter-spacing: 1.6pt; text-transform: uppercase; }
            .title { font-size: 19pt; font-weight: 700; color: #0B1220; line-height: 1.15; margin-top: 2pt; }
            .ref { font-size: 8.6pt; color: #475569; margin-top: 3pt; }
            .chip { display: inline-block; font-size: 7pt; font-weight: 700; letter-spacing: 0.7pt; text-transform: uppercase;
                    padding: 2.5pt 7pt; border-radius: 8pt; margin-left: 3pt; margin-top: 3pt; white-space: nowrap; }
            .t-ok { background: #DCFCE7; color: #166534; }
            .t-warn { background: #FEF3C7; color: #92400E; }
            .t-bad { background: #FEE2E2; color: #991B1B; }
            .t-crit { background: #991B1B; color: #FFFFFF; }
            .t-info { background: #DBEAFE; color: #1E40AF; }
            .t-neutral { background: #F1F5F9; color: #334155; }

            .lbl { font-size: 6.5pt; letter-spacing: 0.9pt; text-transform: uppercase; color: #64748B; font-weight: 700; margin-bottom: 2pt; }
            .facts { margin-top: 10pt; background: #F8FAFC; }
            .facts td { padding: 6pt 8pt 7pt 8pt; border-top: 2pt solid #1B3A6B; border-right: 1.5pt solid #FFFFFF; }
            .fv { font-size: 9pt; font-weight: 700; color: #0B1220; }

            .tiles { margin-top: 10pt; }
            .tile { background: #F8FAFC; padding: 7pt 9pt 8pt 9pt; border-left: 3pt solid #1B3A6B; }
            .tgap { width: 5pt; }
            .tv { font-size: 16pt; font-weight: 700; color: #0B1220; line-height: 1.1; }
            .ts { font-size: 7pt; color: #64748B; margin-top: 2pt; }
            .e-ok { border-left-color: #16A34A; } .e-warn { border-left-color: #D97706; } .e-bad { border-left-color: #DC2626; }
            .e-critical { border-left-color: #991B1B; } .e-info { border-left-color: #2563EB; } .e-neutral { border-left-color: #94A3B8; }

            .sec { margin-top: 14pt; margin-bottom: 5pt; page-break-after: avoid; }
            .sec table { width: auto; }
            .sec-n { width: 15pt; height: 15pt; text-align: center; vertical-align: middle; font-size: 7.6pt; font-weight: 700; border-radius: 3pt; }
            .sec-t { padding-left: 7pt; vertical-align: middle; font-size: 9.6pt; font-weight: 700; color: #0B1220; letter-spacing: 0.2pt; }

            .kv { margin-top: 2pt; }
            .kv td { padding: 4pt 6pt 4pt 0; border-bottom: 0.5pt solid #EEF2F6; font-size: 8.4pt; }
            .kv td.k { color: #64748B; width: 17%; }
            .kv td.v { color: #0B1220; font-weight: 700; width: 33%; padding-right: 14pt; }

            .grid { margin-top: 3pt; -fs-table-paginate: paginate; }
            .grid th { font-size: 6.6pt; letter-spacing: 0.7pt; text-transform: uppercase; color: #475569; font-weight: 700;
                       padding: 5pt 6pt; border-bottom: 1.2pt solid #1B3A6B; text-align: left; }
            .grid th.n { text-align: right; }
            .grid td { padding: 4.5pt 6pt; border-bottom: 0.5pt solid #E2E8F0; font-size: 8.2pt; }
            .grid tr { page-break-inside: avoid; }
            .grid tr.zebra td { background: #FBFCFE; }
            .grid tr.row-bad td { background: #FEF2F2; }
            .grid tr.row-warn td { background: #FFFBEB; }
            .grid tr.row-total td { font-weight: 700; color: #0B1220; border-top: 1pt solid #0B1220; border-bottom: none; background: #F8FAFC; }
            .grid .d { font-weight: 700; color: #0B1220; }
            .grid .s { color: #64748B; font-size: 7.2pt; margin-top: 1pt; }
            .grid .chip { margin-left: 0; margin-top: 0; }

            .bar-bg { background: #E9EEF4; height: 5pt; border-radius: 2.5pt; width: 100%; }
            .bar-fg { height: 5pt; border-radius: 2.5pt; background: #1B3A6B; }
            .f-ok { background: #16A34A; } .f-warn { background: #D97706; } .f-bad { background: #DC2626; }
            .f-critical { background: #991B1B; } .f-info { background: #2563EB; } .f-neutral { background: #94A3B8; }

            .shares td { padding: 3.5pt 0; vertical-align: middle; }
            .shares .sh-l { width: 34%; white-space: nowrap; }
            .shares .sh-l .chip { margin-left: 0; margin-top: 0; }
            .shares .sh-b { width: 46%; padding-right: 10pt; }
            .shares .sh-n { width: 10%; text-align: right; font-weight: 700; color: #0B1220; }
            .shares .sh-p { width: 10%; text-align: right; color: #64748B; }

            .tl { margin-top: 4pt; }
            .tl tr { page-break-inside: avoid; }
            .tl-at { width: 22%; font-size: 7.8pt; color: #475569; padding: 0 8pt 10pt 0; white-space: nowrap; }
            .tl-rail { width: 14pt; border-left: 1.2pt solid #CBD5E1; }
            .tl-last { border-left-color: #FFFFFF; }
            .dot { width: 8pt; height: 8pt; border-radius: 4pt; background: #FFFFFF; border: 2pt solid #1B3A6B; margin-left: -4.6pt; margin-top: 1pt; }
            .d-ok { border-color: #16A34A; } .d-warn { border-color: #D97706; } .d-bad { border-color: #DC2626; }
            .d-critical { border-color: #991B1B; } .d-info { border-color: #2563EB; } .d-neutral { border-color: #94A3B8; }
            .tl-body { padding: 0 0 10pt 4pt; }
            .tl-body .d { font-weight: 700; color: #0B1220; }
            .tl-body .s { font-size: 7.4pt; color: #64748B; }
            .tl-note { margin-top: 2pt; color: #334155; }
            .tl-note p { margin: 0 0 2pt 0; }

            .call { margin-top: 10pt; padding: 8pt 11pt; border-left: 3pt solid #1B3A6B; background: #F8FAFC; page-break-inside: avoid; }
            .call-h { font-size: 7.4pt; font-weight: 700; letter-spacing: 1pt; text-transform: uppercase; margin-bottom: 3pt; color: #0B1220; }
            .call p { margin: 0 0 3pt 0; }
            .c-ok { border-left-color: #16A34A; background: #F0FDF4; }
            .c-warn { border-left-color: #D97706; background: #FFFBEB; }
            .c-bad, .c-critical { border-left-color: #DC2626; background: #FEF2F2; }
            .c-bad .call-h, .c-critical .call-h { color: #991B1B; }
            .c-info { border-left-color: #2563EB; background: #EFF6FF; }

            .chiprow .chip { margin-left: 0; margin-right: 4pt; }
            .narr { border: 0.6pt solid #E2E8F0; padding: 9pt 11pt; font-size: 9pt; line-height: 1.55; color: #1F2937; }

            .sign { margin-top: 16pt; page-break-inside: avoid; }
            .sgap { width: 10pt; }
            .sbox { border: 0.6pt solid #CBD5E1; padding: 7pt 9pt 4pt 9pt; }
            .slines td { padding: 16pt 0 2pt 0; border-bottom: 0.7pt solid #94A3B8; font-size: 6.6pt; color: #94A3B8; vertical-align: bottom; }

            .labels { -fs-table-paginate: paginate; }
            .labels td.lcell { width: 50%; padding: 4pt; }
            .labels tr { page-break-inside: avoid; }
            .label { border: 1pt dashed #94A3B8; text-align: center; page-break-inside: avoid; }
            .label-top { color: #FFFFFF; font-size: 6.8pt; font-weight: 700; letter-spacing: 1.6pt; text-transform: uppercase; padding: 4pt 6pt; }
            .label-body { padding: 8pt 8pt 7pt 8pt; }
            .lnum { display: inline-block; border: 1.4pt solid #1B3A6B; border-radius: 9pt; font-size: 8pt; font-weight: 700; padding: 1pt 8pt; }
            .qr { margin: 6pt auto 4pt auto; display: block; }
            .lname { font-size: 12.5pt; font-weight: 700; color: #0B1220; margin-top: 3pt; line-height: 1.2; }
            .lsite { font-size: 8pt; color: #475569; margin-top: 1pt; }
            .ldesc { font-size: 7.4pt; color: #64748B; margin-top: 2pt; }
            .lfoot { font-size: 6.4pt; color: #64748B; border-top: 0.5pt solid #E2E8F0; padding: 4pt 6pt; }
            """;
}
