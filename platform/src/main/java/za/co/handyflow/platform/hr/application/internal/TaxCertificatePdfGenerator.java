package za.co.handyflow.platform.hr.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.dto.TaxCertificateDtos.Certificate;
import za.co.handyflow.platform.hr.dto.TaxCertificateDtos.Line;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import static za.co.handyflow.platform.hr.application.internal.HrPdfHtml.esc;

/**
 * An employee's tax certificate (IRP5 or IT3(a)) as a PDF: who it is for, the period, and the SARS code and amount of each line. It carries the
 * figures that were sent to SARS, laid out for the employee to read. It is not SARS's own printed form.
 */
@Component
public class TaxCertificatePdfGenerator {

    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private static NumberFormat money() {
        NumberFormat f = NumberFormat.getInstance(new Locale("en", "ZA"));
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return f;
    }

    /** Which block of the certificate a code belongs to. */
    static String section(String code) {
        if (code.startsWith("36") || code.startsWith("37") || code.startsWith("38") || code.startsWith("39")) return "Income";
        if (code.equals("4102") || code.equals("4101") || code.equals("4115") || code.equals("4116") || code.equals("4141") || code.equals("4142") || code.equals("4149"))
            return "Tax, UIF and SDL";
        return "Deductions and contributions";
    }

    public byte[] generate(Certificate c, String employerName, String employerPayeReference) {
        try {
            return renderer.print(html(c, employerName, employerPayeReference));
        } catch (Exception e) {
            throw new IllegalStateException("The certificate PDF could not be made: " + e.getMessage(), e);
        }
    }

    private static final String CSS = """
            body { font-size: 10pt; }
            .head { background: #1B3A6B; color: #FFFFFF; padding: 14pt; }
            .head .type { font-size: 26pt; font-weight: 700; } .head .sub { font-size: 10pt; } .head .small { font-size: 9pt; } .head .year { font-size: 18pt; font-weight: 700; }
            .cancelled { margin-top: 8pt; padding: 6pt; background: #FEE2E2; color: #991B1B; font-size: 10pt; font-weight: 700; text-align: center; }
            .box { border: 0.5pt solid #E2E8F0; padding: 8pt; }
            .box .t { font-size: 8pt; font-weight: 700; color: #64748B; margin-bottom: 2pt; }
            .box .l { font-size: 10pt; }
            .sec { font-size: 11pt; font-weight: 700; color: #1B3A6B; margin: 14pt 0 4pt 0; page-break-after: avoid; }
            .lines th { background: #1B3A6B; color: #FFFFFF; font-size: 9pt; padding: 5pt; }
            .lines td { font-size: 9.5pt; padding: 4pt; }
            .lines tr { page-break-inside: avoid; }
            .alt td { background: #F1F5F9; }
            .note { font-size: 8pt; color: #64748B; margin-top: 18pt; }
            """;

    /** The finished HTML of a certificate, with every value escaped. */
    String html(Certificate c, String employerName, String employerPayeReference) {
        NumberFormat zar = money();
        StringBuilder b = new StringBuilder();
        String type = "IT3A".equals(c.certificateType()) ? "IT3(a)" : c.certificateType() == null ? "Tax certificate" : c.certificateType();
        b.append("<table class=\"head\"><tr><td style=\"width:65%\"><div class=\"type\">").append(esc(type)).append("</div><div class=\"sub\">Employees' tax certificate</div></td>")
                .append("<td class=\"r\" style=\"width:35%\"><div class=\"small\">Year of assessment</div><div class=\"year\">").append(c.taxYear()).append("</div><div class=\"small\">")
                .append("INTERIM".equals(c.period()) ? "Interim (to 31 August)" : "Annual").append("</div></td></tr></table>");
        if ("CANCELLED".equals(c.status()))
            b.append("<div class=\"cancelled\">").append(esc("CANCELLED" + (c.cancelReason() == null ? "" : ": " + c.cancelReason()) + ". Do not use this certificate.")).append("</div>");

        b.append("<table style=\"margin-top:14pt\"><tr><td style=\"width:50%\">")
                .append(block("Employer", List.of(employerName == null ? "" : employerName, "PAYE reference: " + (employerPayeReference == null ? "not set" : employerPayeReference))))
                .append("</td><td style=\"width:50%\">")
                .append(block("Employee", List.of(c.employeeName() == null ? "" : c.employeeName(), identification(c),
                        "Income tax number: " + (c.taxNumber() == null ? "not recorded" : c.taxNumber()),
                        "Employee number: " + (c.employeeNumber() == null ? "" : c.employeeNumber()))))
                .append("</td></tr></table>");

        b.append("<table style=\"margin-top:8pt\"><tr><td style=\"width:34%\">")
                .append(block("Certificate number", List.of(c.certificateNumber() == null ? "" : c.certificateNumber())))
                .append("</td><td style=\"width:33%\">")
                .append(block("Period", List.of(c.periodFrom() == null ? "" : DATE.format(c.periodFrom()) + " to " + (c.periodTo() == null ? "" : DATE.format(c.periodTo())))))
                .append("</td><td style=\"width:33%\">")
                .append(block("Issued", List.of(c.issuedAt() == null ? "" : DATE.format(c.issuedAt().atZone(java.time.ZoneId.of("Africa/Johannesburg"))) + (c.version() > 1 ? " (version " + c.version() + ")" : ""))))
                .append("</td></tr></table>");

        for (String section : List.of("Income", "Deductions and contributions", "Tax, UIF and SDL")) {
            List<Line> lines = c.lines().stream().filter(l -> section.equals(section(l.code()))).toList();
            if (lines.isEmpty()) continue;
            b.append("<div class=\"sec\">").append(esc(section)).append("</div>");
            b.append("<table class=\"lines\"><thead><tr><th style=\"width:12%\">Code</th><th style=\"width:68%\">Description</th><th class=\"r\" style=\"width:20%\">Amount (R)</th></tr></thead><tbody>");
            int i = 0;
            for (Line l : lines) {
                b.append(i++ % 2 == 1 ? "<tr class=\"alt\">" : "<tr>").append("<td>").append(esc(l.code())).append("</td><td>").append(esc(l.description()))
                        .append("</td><td class=\"r\">").append(esc(zar.format(l.amount() == null ? BigDecimal.ZERO : l.amount()))).append("</td></tr>");
            }
            b.append("</tbody></table>");
        }
        b.append("<div class=\"note\">These are the figures reported to SARS for this period. Keep this certificate with your tax records; you need it when you "
                + "submit your income tax return. It is produced from your employer's payroll and is not SARS's printed form.</div>");
        String footer = (c.certificateNumber() == null ? "Tax certificate" : c.certificateNumber());
        return HrPdfHtml.page(footer, CSS, b.toString());
    }

    private static String block(String title, List<String> rows) {
        StringBuilder b = new StringBuilder("<div class=\"box\"><div class=\"t\">").append(esc(title)).append("</div>");
        for (String r : rows) b.append("<div class=\"l\">").append(esc(r)).append("</div>");
        return b.append("</div>").toString();
    }

    /** "ID number: ..." when there is one, otherwise the passport and its country. */
    static String identification(Certificate c) {
        boolean id = c.idNumber() != null && !c.idNumber().isBlank();
        boolean passport = c.passportNumber() != null && !c.passportNumber().isBlank();
        if (id || !passport) return "ID number: " + (id ? c.idNumber() : "not recorded");
        return "Passport: " + c.passportNumber() + (c.passportCountry() == null || c.passportCountry().isBlank() ? "" : " (" + c.passportCountry() + ")");
    }
}
