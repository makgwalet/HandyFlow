package za.co.handyflow.platform.hr.application.internal;

import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Employer;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static za.co.handyflow.platform.hr.application.internal.HrDocumentKit.*;

/**
 * An HR letter as HTML: the company's letterhead, the reference and date, who it is for, the subject, the body as written in the
 * template, a signature block and, when the letter asks for it, a receipt acknowledgement for the employee to sign.
 * <p>
 * Pure, like {@link PayslipDocument}. The body is the merged template text: blank lines separate paragraphs, single line breaks are
 * kept, and a line in capitals on its own (PRIVATE AND CONFIDENTIAL, CERTIFICATE OF SERVICE) is set in bold.
 */
public final class LetterDocument {

    private LetterDocument() {}

    /**
     * @param recipient      the employee's name; null for letters "to whom it may concern"
     * @param confidential   marks the letter private and confidential (discipline, incapacity, grievance)
     * @param signatoryName  who issued it; null leaves a blank line to sign on
     * @param status         DRAFT, ISSUED or VOID; a draft or a voided letter carries a watermark
     */
    public record Print(String number, LocalDate issuedOn, String subject, String body,
                        String recipient, String recipientNumber, String recipientJobTitle,
                        boolean confidential, String signatoryName, String signatoryTitle,
                        boolean requiresAck, String status) {}

    public static String html(Print l, DocumentBranding brand, Employer employer) {
        StringBuilder b = new StringBuilder(8_000);

        // Letterhead on the left, reference block on the right.
        b.append("<table class=\"head\"><tr><td class=\"head-left\">");
        if (brand.hasLogo()) {
            b.append("<img class=\"logo\" src=\"").append(brand.logoDataUri()).append("\" alt=\"\"/>");
            b.append("<div class=\"company\">").append(esc(employer.name())).append("</div>");
        } else {
            b.append("<div class=\"company-big accent-text\">").append(esc(employer.name())).append("</div>");
        }
        for (String a : employer.addressLines()) if (present(a)) b.append("<div class=\"muted small\">").append(esc(a)).append("</div>");
        if (present(employer.contactLine())) b.append("<div class=\"muted small\">").append(esc(employer.contactLine())).append("</div>");
        b.append("</td><td class=\"head-right\">");
        b.append("<table class=\"ref\">");
        refRow(b, "Our reference", l.number());
        refRow(b, "Date", DocumentFormat.date(l.issuedOn()));
        if (present(l.recipientNumber())) refRow(b, "Employee no.", l.recipientNumber());
        b.append("</table></td></tr></table>");

        b.append("<div class=\"letter\">");
        if (l.confidential()) b.append("<div class=\"conf accent-text\">Private and confidential</div>");
        if (present(l.recipient())) {
            b.append("<div class=\"to\"><div class=\"strong\">").append(esc(l.recipient())).append("</div>");
            if (present(l.recipientJobTitle())) b.append("<div class=\"muted\">").append(esc(l.recipientJobTitle())).append("</div>");
            b.append("</div>");
        }
        b.append("<div class=\"subject accent-border\">").append(esc(l.subject())).append("</div>");
        b.append(body(withoutRepeats(l.body(), l, employer.name())));

        // Signature for the company.
        b.append("<table class=\"sign avoid\"><tr><td style=\"width:58%\">");
        b.append("<div class=\"label\">Signed for ").append(esc(employer.name())).append("</div>");
        b.append("<div class=\"sigline\"></div>");
        b.append("<div class=\"strong\">").append(esc(or(l.signatoryName(), " "))).append("</div>");
        b.append("<div class=\"muted small\">").append(esc(or(l.signatoryTitle(), "Human Resources"))).append("</div>");
        b.append("</td><td><div class=\"label\">Date</div><div class=\"sigline\"></div><div class=\"muted small\">")
                .append(esc(DocumentFormat.date(l.issuedOn()))).append("</div></td></tr></table>");

        if (l.requiresAck()) {
            b.append("<div class=\"ack avoid\"><div class=\"label accent-text\">Acknowledgement of receipt</div>");
            b.append("<p>I, ").append(present(l.recipient()) ? "<b>" + esc(l.recipient()) + "</b>" : "______________________________")
                    .append(", confirm that I received this letter (reference ").append(esc(l.number())).append(").</p>");
            b.append("<p class=\"muted small\">My signature confirms receipt only. It does not mean that I agree with what the letter says. "
                    + "I may also confirm receipt in the employee self-service area.</p>");
            b.append("<table class=\"sign\"><tr><td style=\"width:58%\"><div class=\"sigline\"></div><div class=\"muted small\">Employee's signature</div></td>")
                    .append("<td><div class=\"sigline\"></div><div class=\"muted small\">Date</div></td></tr></table>");
            b.append("<table class=\"sign\"><tr><td style=\"width:58%\"><div class=\"sigline\"></div><div class=\"muted small\">Witness (if the employee declines to sign)</div></td>")
                    .append("<td><div class=\"sigline\"></div><div class=\"muted small\">Date</div></td></tr></table>");
            b.append("</div>");
        }
        b.append("</div>");

        String watermark = "VOID".equals(l.status()) ? "VOID" : "DRAFT".equals(l.status()) ? "DRAFT" : null;
        String footer = or(employer.name(), "") + "  ·  " + or(l.number(), "") + (l.confidential() ? "  ·  Private and confidential" : "");
        return page(or(l.subject(), "Letter"), brand, footer, watermark, LETTER_CSS, b.toString());
    }

    private static void refRow(StringBuilder b, String label, String value) {
        b.append("<tr><td class=\"rk\">").append(esc(label)).append("</td><td class=\"rv\">").append(esc(value)).append("</td></tr>");
    }

    /**
     * The body without what the page already prints: a first line that is just the date, a "PRIVATE AND CONFIDENTIAL" line when the
     * letter is marked confidential, a "To: name" line when the addressee is printed, and the closing "company / Human Resources"
     * that the signature block replaces. Everything else is left exactly as HR wrote it.
     */
    static String withoutRepeats(String text, Print l, String companyName) {
        if (text == null) return null;
        List<String> paras = new ArrayList<>();
        for (String block : text.replace("\r\n", "\n").split("\n\\s*\n")) if (!block.isBlank()) paras.add(block.strip());
        String date = l.issuedOn() == null ? null : DocumentFormat.date(l.issuedOn());
        if (!paras.isEmpty() && date != null && paras.get(0).equalsIgnoreCase(date)) paras.remove(0);
        for (int i = 0; i < Math.min(2, paras.size()); i++) {
            List<String> kept = new ArrayList<>();
            for (String line : paras.get(i).split("\n")) {
                String t = line.strip();
                if (l.confidential() && t.equalsIgnoreCase("PRIVATE AND CONFIDENTIAL")) continue;
                if (present(l.recipient()) && t.toLowerCase(java.util.Locale.ROOT).startsWith("to: " + l.recipient().toLowerCase(java.util.Locale.ROOT))) continue;
                kept.add(line);
            }
            paras.set(i, String.join("\n", kept));
        }
        if (!paras.isEmpty() && present(companyName)) {
            String last = paras.get(paras.size() - 1).replaceAll("\\s+", " ").trim();
            if (last.equalsIgnoreCase(companyName.trim() + " Human Resources")) paras.remove(paras.size() - 1);
        }
        paras.removeIf(String::isBlank);
        return String.join("\n\n", paras);
    }

    /** Paragraphs from the merged template text. */
    static String body(String text) {
        if (text == null) return "";
        StringBuilder h = new StringBuilder();
        for (String block : text.replace("\r\n", "\n").split("\n\\s*\n")) {
            String t = block.strip();
            if (t.isEmpty()) continue;
            List<String> lines = new ArrayList<>(List.of(t.split("\n")));
            boolean heading = lines.size() == 1 && isCapitals(t);
            h.append(heading ? "<p class=\"para strong\">" : "<p class=\"para\">");
            for (int i = 0; i < lines.size(); i++) {
                if (i > 0) h.append("<br/>");
                String line = lines.get(i).strip();
                h.append(isCapitals(line) && lines.size() > 1 ? "<b>" + esc(line) + "</b>" : esc(line));
            }
            h.append("</p>");
        }
        return h.toString();
    }

    /** A short line written in capitals: a heading in the letter. */
    static boolean isCapitals(String line) {
        if (line.length() < 4 || line.length() > 60) return false;
        boolean letter = false;
        for (char c : line.toCharArray()) {
            if (Character.isLowerCase(c)) return false;
            if (Character.isLetter(c)) letter = true;
        }
        return letter;
    }

    private static final String LETTER_CSS = """
            .ref { width: auto; margin-left: auto; }
            .ref td { padding: 1.4pt 0; font-size: 8pt; }
            .ref td.rk { color: #6B7685; padding-right: 10pt; text-align: right; }
            .ref td.rv { font-weight: 700; color: #111827; text-align: right; }
            .letter { margin: 20pt 6mm 0 6mm; font-size: 10pt; line-height: 1.58; color: #1F2733; }
            .conf { font-size: 7.4pt; font-weight: 700; letter-spacing: .16em; text-transform: uppercase; margin-bottom: 10pt; }
            .to { margin-bottom: 14pt; line-height: 1.45; }
            .subject { font-size: 12pt; font-weight: 700; color: #111827; padding-left: 9pt; border-left-width: 2.6pt; border-left-style: solid;
                       margin-bottom: 14pt; line-height: 1.35; }
            .para { margin: 0 0 9pt 0; }
            .sign { margin-top: 16pt; }
            .sign td { padding-right: 18pt; }
            .sigline { border-bottom: 0.8pt solid #1F2733; height: 24pt; margin-bottom: 4pt; }
            .ack { margin-top: 16pt; padding: 10pt 12pt 12pt 12pt; border: 0.7pt solid #E3E7ED; border-radius: 4pt; font-size: 9pt; }
            .ack p { margin: 0 0 5pt 0; }
            .ack .sign { margin-top: 10pt; }
            """;
}
