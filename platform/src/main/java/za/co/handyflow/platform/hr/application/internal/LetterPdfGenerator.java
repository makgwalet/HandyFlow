package za.co.handyflow.platform.hr.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.domain.model.LetterRules;
import za.co.handyflow.platform.hr.domain.model.LetterheadRules.Letterhead;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.time.LocalDate;

import static za.co.handyflow.platform.hr.application.internal.HrPdfHtml.esc;
import static za.co.handyflow.platform.hr.application.internal.HrPdfHtml.escLines;

/** Makes the PDF of an issued letter from its final wording. Plain text only: a blank line starts a new paragraph, a line break is kept. */
@Component
public class LetterPdfGenerator {

    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();

    private static final String CSS = """
            body { font-size: 10.5pt; line-height: 1.3; }
            .logo { max-height: 56pt; max-width: 140pt; margin-bottom: 6pt; }
            .co { font-size: 18pt; font-weight: 700; color: #1B3A6B; margin: 0 0 2pt 0; }
            .line { font-size: 9pt; color: #64748B; margin: 0; }
            .ref { font-size: 9pt; color: #64748B; margin: 6pt 0 6pt 0; }
            .rule { border-bottom: 1.5pt solid #1B3A6B; margin: 4pt 0 12pt 0; height: 0; }
            .subject { font-size: 13pt; font-weight: 700; margin: 0 0 12pt 0; }
            .para { margin: 0 0 10pt 0; }
            """;

    /** A letter with only the company's name at the top. */
    public byte[] generate(String companyName, String number, LocalDate issuedOn, String subject, String body) {
        return generate(Letterhead.plain(companyName), number, issuedOn, subject, body);
    }

    public byte[] generate(Letterhead head, String number, LocalDate issuedOn, String subject, String body) {
        try {
            return renderer.print(html(head, number, issuedOn, subject, body));
        } catch (Exception e) {
            throw new IllegalStateException("The letter could not be made into a PDF: " + e.getMessage(), e);
        }
    }

    /** The finished HTML, with every value escaped. A logo that cannot be read is left out; the letter still goes ahead. */
    String html(Letterhead head, String number, LocalDate issuedOn, String subject, String body) {
        StringBuilder b = new StringBuilder();
        String logo = head.hasLogo() ? HrPdfHtml.logoDataUri(head.logo()) : null;
        if (logo != null) b.append("<img class=\"logo\" src=\"").append(logo).append("\"/>");
        b.append("<p class=\"co\">").append(esc(head.name())).append("</p>");
        for (String line : head.lines()) b.append("<p class=\"line\">").append(esc(line)).append("</p>");
        b.append("<p class=\"ref\">Ref ").append(esc(number)).append(" · ").append(esc(LetterRules.longDate(issuedOn))).append("</p>");
        b.append("<div class=\"rule\"></div>");
        b.append("<p class=\"subject\">").append(esc(subject)).append("</p>");
        String text = body == null ? "" : body;
        for (String block : text.replace("\r\n", "\n").split("\n\\s*\n")) {
            String t = block.strip();
            if (t.isEmpty()) continue;
            b.append("<p class=\"para\">").append(escLines(t)).append("</p>");
        }
        return HrPdfHtml.page(head.name() + " · " + number, CSS, b.toString());
    }
}
