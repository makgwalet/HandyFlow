package za.co.handyflow.platform.compliancetender.application.internal.submission;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.helper.W3CDom;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Draws a text section as designed A4 pages: a letterhead (logo, company, contact details) on the first page,
 * a thin running header on later pages, and a footer naming the company, the tender and the section.
 * <ul>
 *   <li><b>Cover letter</b>: laid out as a letter — date, addressee, a "Re:" line, then the text as written.</li>
 *   <li><b>Company profile</b>: lines written as "Label: value" become a facts table; "## " lines are headings.</li>
 *   <li><b>Everything else</b>: a titled page with the text line by line.</li>
 * </ul>
 * The person's text is never changed or extended. A missing or broken logo, or a missing font file, degrades to
 * the plain version rather than failing the build.
 * <p>
 * Written as HTML and printed with OpenHTMLtoPDF on PDFBox (the same path as the platform's other documents), which
 * replaced iText 7 here (ADR-005 decision 4; iText is AGPL). Every piece of text is escaped before it goes in, so
 * what a person types can never become markup. UNVERIFIED against a real run when written: the first Maven run of
 * {@code TextSectionRendererTest} is the check, and the look of the pages should be compared with the iText version.
 */
@Slf4j
@Component
public class TextSectionRenderer implements SectionRenderer {

    private static final String REGULAR = "/fonts/LiberationSans-Regular.ttf";
    private static final String BOLD = "/fonts/LiberationSans-Bold.ttf";
    private static final DateTimeFormatter LETTER_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final Pattern FACT = Pattern.compile("^([^:#]{1,40}):\\s+(\\S.*)$");
    private static final int MAX_LOGO_BYTES = 2 * 1024 * 1024;
    private static final long MAX_LOGO_PIXELS = 16_000_000L;

    @Override
    public byte[] render(Letterhead letterhead, SectionType section, String text) {
        Letterhead lh = letterhead == null ? Letterhead.plain(null) : letterhead;
        String body = text == null ? "" : text;
        StringBuilder html = new StringBuilder(4096);
        html.append("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"/><style>").append(css(lh, section.title())).append("</style></head><body>");
        letterhead(html, lh);
        if ("COVER_LETTER".equals(section.key())) {
            letterOpening(html, lh);
            lines(html, body, false);
        } else {
            title(html, section.title(), lh);
            lines(html, body, "COMPANY_PROFILE".equals(section.key()));
        }
        html.append("</body></html>");
        return print(html.toString());
    }

    // ── Printing ──────────────────────────────────────────────────────────────

    public static byte[] print(String html) {
        try {
            org.w3c.dom.Document dom = new W3CDom().fromJsoup(Jsoup.parse(html));
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            if (TextSectionRenderer.class.getResource(REGULAR) != null && TextSectionRenderer.class.getResource(BOLD) != null) {
                builder.useFont(() -> stream(REGULAR), "Liberation Sans", 400, BaseRendererBuilder.FontStyle.NORMAL, true);
                builder.useFont(() -> stream(BOLD), "Liberation Sans", 700, BaseRendererBuilder.FontStyle.NORMAL, true);
            } else {
                log.warn("The embedded fonts could not be found; using the built-in sans-serif font.");
            }
            builder.withW3cDocument(dom, null);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("The section could not be drawn.", e);
        } catch (RuntimeException e) {
            throw new IllegalStateException("The section could not be drawn.", e);
        }
    }

    private static InputStream stream(String path) {
        return TextSectionRenderer.class.getResourceAsStream(path);
    }

    // ── Page set-up ───────────────────────────────────────────────────────────

    /** The running header from page 2 and the footer on every page, as page margin boxes. */
    private static String css(Letterhead lh, String sectionTitle) {
        List<String> parts = new ArrayList<>();
        if (lh.hasCompany()) parts.add(lh.companyName());
        if (notBlank(lh.tenderNumber())) parts.add(lh.tenderNumber());
        parts.add(sectionTitle);
        String footer = cssString(String.join("  ·  ", parts));
        String header = lh.hasCompany() ? cssString(lh.companyName()) : "\"\"";
        return """
                @page { size: A4; margin: 46pt 54pt 62pt 54pt;
                  @top-left { content: %s; font-family: 'Liberation Sans', sans-serif; font-weight: 700; font-size: 8.5pt; color: #1B3A6B; border-bottom: 1.2pt solid #0D9488; vertical-align: bottom; padding-bottom: 3pt; }
                  @bottom-left { content: %s; font-family: 'Liberation Sans', sans-serif; font-size: 8pt; color: #64748B; border-top: 0.75pt solid #E2E8F0; vertical-align: top; padding-top: 6pt; }
                  @bottom-right { content: "Page " counter(page); font-family: 'Liberation Sans', sans-serif; font-size: 8pt; color: #64748B; border-top: 0.75pt solid #E2E8F0; vertical-align: top; padding-top: 6pt; }
                }
                @page :first { @top-left { content: ""; border-bottom: none; } }
                body { font-family: 'Liberation Sans', Helvetica, sans-serif; font-size: 10.5pt; color: #0F172A; margin: 0; line-height: 1.3; }
                table { border-collapse: collapse; width: 100%%; }
                td { vertical-align: top; padding: 0; }
                p { margin: 0 0 3pt 0; }
                .company { font-weight: 700; color: #1B3A6B; margin: 0; }
                .contact { font-size: 8.5pt; color: #64748B; margin: 0; text-align: right; line-height: 1.25; }
                .rule { border-bottom: 2.5pt solid #0D9488; margin: 8pt 0 18pt 0; height: 1pt; }
                .logo { max-height: 46pt; max-width: 150pt; margin-bottom: 4pt; }
                .title { font-size: 20pt; font-weight: 700; color: #1B3A6B; margin: 0; }
                .sub { font-size: 9.5pt; color: #64748B; margin: 2pt 0 14pt 0; }
                .date { font-size: 10pt; color: #64748B; margin-bottom: 12pt; }
                .to { font-size: 10.5pt; margin: 0; }
                .re { font-weight: 700; font-size: 11pt; color: #1B3A6B; margin: 12pt 0 2pt 0; }
                .closing { font-size: 9pt; color: #64748B; margin-bottom: 14pt; }
                h2 { font-size: 12pt; font-weight: 700; color: #0D9488; margin: 14pt 0 4pt 0; page-break-after: avoid; }
                .facts td { border-bottom: 0.75pt solid #E2E8F0; padding: 6pt 8pt; }
                .facts td.k { width: 31%%; font-weight: 700; font-size: 9.5pt; color: #64748B; }
                .facts td.v { font-size: 10.5pt; }
                .facts tr.shade td { background: #F1F5F9; }
                .facts { margin-bottom: 6pt; }
                """.formatted(header, footer);
    }

    // ── Letterhead ────────────────────────────────────────────────────────────

    private static void letterhead(StringBuilder html, Letterhead lh) {
        html.append("<table><tr><td style=\"width:55%\">");
        String logo = logoUri(lh.logo());
        if (logo != null) html.append("<img class=\"logo\" src=\"").append(logo).append("\"/>");
        if (lh.hasCompany()) {
            html.append("<p class=\"company\" style=\"font-size:").append(logo == null ? "17pt" : "12pt").append("\">").append(esc(lh.companyName())).append("</p>");
        }
        html.append("</td><td style=\"width:45%\">");
        for (String line : lh.contactLines()) html.append("<p class=\"contact\">").append(esc(line)).append("</p>");
        html.append("</td></tr></table><div class=\"rule\"></div>");
    }

    /** A data URI for a PNG or JPEG logo that decodes and is not absurdly large; null for anything else, so the letterhead shows the name alone. */
    public static String logoUri(byte[] bytes) {
        if (bytes == null || bytes.length < 8 || bytes.length > MAX_LOGO_BYTES) return null;
        String mime;
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') mime = "image/png";
        else if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) mime = "image/jpeg";
        else { log.warn("The logo is not a PNG or JPEG; the letterhead will show the name only."); return null; }
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_LOGO_PIXELS) return null;
            } finally {
                reader.dispose();
            }
            return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
        } catch (Exception e) {
            log.warn("The logo could not be read; the letterhead will show the name only: {}", e.getMessage());
            return null;
        }
    }

    // ── Cover letter ──────────────────────────────────────────────────────────

    private static void letterOpening(StringBuilder html, Letterhead lh) {
        html.append("<p class=\"date\">").append(esc(LocalDate.now(ZoneId.of("Africa/Johannesburg")).format(LETTER_DATE))).append("</p>");
        if (notBlank(lh.authority())) {
            html.append("<p class=\"to\" style=\"font-weight:700\">The Bid Committee</p>");
            html.append("<p class=\"to\" style=\"margin-bottom:12pt\">").append(esc(lh.authority())).append("</p>");
        }
        List<String> re = new ArrayList<>();
        if (notBlank(lh.authorityReference())) re.add("Tender " + lh.authorityReference().trim());
        else if (notBlank(lh.tenderNumber())) re.add("Tender " + lh.tenderNumber().trim());
        if (notBlank(lh.tenderName())) re.add(lh.tenderName().trim());
        if (!re.isEmpty()) html.append("<p class=\"re\">").append(esc("Re: " + String.join(" — ", re))).append("</p>");
        if (notBlank(lh.closingDate())) html.append("<p class=\"closing\">").append(esc("Closing date: " + lh.closingDate())).append("</p>");
        else html.append("<p>&#160;</p>");
    }

    // ── Titled sections ───────────────────────────────────────────────────────

    private static void title(StringBuilder html, String title, Letterhead lh) {
        html.append("<p class=\"title\">").append(esc(title)).append("</p>");
        List<String> sub = new ArrayList<>();
        if (notBlank(lh.tenderNumber())) sub.add(lh.tenderNumber().trim());
        if (notBlank(lh.tenderName())) sub.add(lh.tenderName().trim());
        if (sub.isEmpty()) html.append("<p class=\"sub\">&#160;</p>");
        else html.append("<p class=\"sub\">").append(esc(String.join(" · ", sub))).append("</p>");
    }

    // ── Body ──────────────────────────────────────────────────────────────────

    private static void lines(StringBuilder html, String body, boolean facts) {
        List<String[]> pending = new ArrayList<>();
        for (String line : body.split("\\R", -1)) {
            Matcher m = FACT.matcher(line.trim());
            if (facts && !line.startsWith("## ") && m.matches()) {
                pending.add(new String[]{m.group(1).trim(), m.group(2).trim()});
                continue;
            }
            flushFacts(html, pending);
            if (line.startsWith("## ")) html.append("<h2>").append(esc(line.substring(3).trim())).append("</h2>");
            else if (line.isEmpty()) html.append("<p>&#160;</p>");
            else html.append("<p style=\"white-space:pre-wrap\">").append(esc(line)).append("</p>");
        }
        flushFacts(html, pending);
    }

    private static void flushFacts(StringBuilder html, List<String[]> rows) {
        if (rows.isEmpty()) return;
        html.append("<table class=\"facts\">");
        boolean shade = false;
        for (String[] row : rows) {
            html.append(shade ? "<tr class=\"shade\">" : "<tr>").append("<td class=\"k\">").append(esc(row[0])).append("</td><td class=\"v\">").append(esc(row[1])).append("</td></tr>");
            shade = !shade;
        }
        html.append("</table>");
        rows.clear();
    }

    // ── Escaping ──────────────────────────────────────────────────────────────

    /** HTML-escapes the text and drops characters that cannot appear in a document at all, so a person's words can never become markup. */
    public static String esc(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            switch (cp) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                case '\t' -> out.append("    ");
                default -> {
                    boolean legal = cp >= 0x20 && !(cp >= 0x7F && cp <= 0x9F) && cp != 0xFFFE && cp != 0xFFFF && !(cp >= 0xD800 && cp <= 0xDFFF);
                    if (legal) out.appendCodePoint(cp);
                }
            }
        }
        return out.toString();
    }

    /** A CSS string literal for page margin boxes. Quotes, backslashes, line breaks and "<" are escaped so the text cannot end the string or the style block. */
    public static String cssString(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < (s == null ? 0 : s.length()); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '"' || cp == '\\') out.append('\\').appendCodePoint(cp);
            else if (cp == '<' || cp == '>' || cp == '&') out.append('\\').append(String.format("%X", cp)).append(' ');
            else if (cp < 0x20 || (cp >= 0x7F && cp <= 0x9F) || (cp >= 0xD800 && cp <= 0xDFFF)) out.append(' ');
            else out.appendCodePoint(cp);
        }
        return out.append('"').toString();
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
