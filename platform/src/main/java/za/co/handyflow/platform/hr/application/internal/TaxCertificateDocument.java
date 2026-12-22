package za.co.handyflow.platform.hr.application.internal;

import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Employer;
import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Tone;
import za.co.handyflow.platform.hr.dto.TaxCertificateDtos.Certificate;
import za.co.handyflow.platform.hr.dto.TaxCertificateDtos.Line;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static za.co.handyflow.platform.hr.application.internal.HrDocumentKit.*;

/**
 * An employee's IRP5 or IT3(a) as HTML, laid out the way SARS's certificate is read: certificate details, employer, employee, then
 * income, deductions and contributions, and employees' tax, each line with its SARS source code. The fields carry their SARS codes
 * too where SARS's reconciliation spec names them (3010 certificate number, 2020 PAYE and 2022 SDL reference).
 * <p>
 * Pure, like {@link PayslipDocument}. It is a copy from the employer's payroll; the certificate itself goes to SARS in the
 * reconciliation (EMP501).
 */
public final class TaxCertificateDocument {

    private TaxCertificateDocument() {}

    private static final ZoneId SAST = za.co.handyflow.platform.shared.BusinessTime.DEFAULT_ZONE;
    private static final Set<String> TOTALS = Set.of("3699", "3697", "3698", "4149");

    /** Which block of the certificate a code belongs to. */
    static String section(String code) {
        if (code.startsWith("36") || code.startsWith("37") || code.startsWith("38") || code.startsWith("39")) return "Income";
        if (code.equals("4102") || code.equals("4101") || code.equals("4115") || code.equals("4116") || code.equals("4141") || code.equals("4142") || code.equals("4149"))
            return "Tax, UIF and SDL";
        return "Deductions and contributions";
    }

    public static String html(Certificate c, DocumentBranding brand, Employer employer) {
        StringBuilder b = new StringBuilder(10_000);
        String type = "IT3A".equals(c.certificateType()) ? "IT3(a)" : or(c.certificateType(), "Tax certificate");
        String year = PayslipDocument.taxYearLabel(c.taxYear());
        boolean cancelled = "CANCELLED".equals(c.status());
        boolean interim = "INTERIM".equals(c.period());

        b.append(header(brand, employer, "Employees' tax certificate", type, List.of(
                "Year of assessment " + c.taxYear() + " (" + year + ")",
                interim ? "Interim: 1 March to 31 August" : "Annual: 1 March to 28/29 February")));

        b.append(metaStrip(List.of(
                new String[]{"Certificate no. · 3010", c.certificateNumber()},
                new String[]{"Year of assessment", String.valueOf(c.taxYear())},
                new String[]{"Period employed", DocumentFormat.shortDate(c.periodFrom()) + " – " + DocumentFormat.shortDate(c.periodTo())},
                new String[]{"Issued", c.issuedAt() == null ? null : DocumentFormat.shortDate(c.issuedAt().atZone(SAST).toLocalDate())
                        + (c.version() > 1 ? " · v" + c.version() : "")})));

        b.append("<div style=\"margin-top:7pt\">");
        if (cancelled) b.append(pill("Cancelled", Tone.RED));
        else if (c.issuedAt() != null) b.append(pill(c.version() > 1 ? "Issued · replaces version " + (c.version() - 1) : "Issued", Tone.GREEN));
        else b.append(pill("Draft · not issued", Tone.AMBER));
        b.append(" ").append(pill(type.equals("IT3(a)") ? "No tax deducted" : "Tax deducted", Tone.GREY));
        b.append("</div>");

        if (cancelled)
            b.append("<div class=\"notice red\"><p>").append(esc("This certificate was cancelled" + (present(c.cancelReason()) ? ": " + c.cancelReason() : "")
                    + ". Do not use it for your tax return; use the certificate that replaced it.")).append("</p></div>");

        // Employer and employee.
        String ident;
        boolean id = present(c.idNumber());
        if (id || !present(c.passportNumber())) ident = id ? c.idNumber() : "Not recorded";
        else ident = c.passportNumber() + (present(c.passportCountry()) ? " (" + c.passportCountry() + ")" : "");
        b.append(panelRow(List.of(
                new Panel("Employer", "<div class=\"strong\" style=\"margin-bottom:3pt\">" + esc(employer.name()) + "</div>" + keyValues(List.of(
                        new String[]{"PAYE reference · 2020", or(employer.payeReference(), "Not set")},
                        new String[]{"SDL reference · 2022", employer.sdlReference()},
                        new String[]{"UIF reference", employer.uifReference()},
                        new String[]{"Address", employer.addressLines().isEmpty() ? null : String.join(", ", employer.addressLines())}))),
                new Panel("Employee", "<div class=\"strong\" style=\"margin-bottom:3pt\">" + esc(c.employeeName()) + "</div>" + keyValues(List.of(
                        new String[]{id || !present(c.passportNumber()) ? "ID number" : "Passport", ident},
                        new String[]{"Income tax ref.", or(c.taxNumber(), "Not recorded")},
                        new String[]{"Employee no.", c.employeeNumber()},
                        new String[]{"Pay periods", c.payslipCount() > 0 ? String.valueOf(c.payslipCount()) : null}))))));

        for (String section : List.of("Income", "Deductions and contributions", "Tax, UIF and SDL")) {
            List<Line> lines = c.lines().stream().filter(l -> section.equals(section(l.code()))).toList();
            if (lines.isEmpty()) continue;
            b.append("<table class=\"data section avoid\"><thead><tr><th style=\"width:13%\">Code</th><th>")
                    .append(esc(section)).append("</th><th class=\"num\" style=\"width:24%\">Amount</th></tr></thead><tbody>");
            for (Line l : lines) {
                boolean total = TOTALS.contains(l.code());
                b.append("<tr").append(total ? " class=\"totalrow\"" : "").append("><td class=\"code\">").append(esc(l.code()))
                        .append("</td><td").append(total ? " class=\"strong\"" : "").append(">").append(esc(l.description()))
                        .append("</td><td class=\"num").append(total ? " strong" : "").append("\">")
                        .append(esc(DocumentFormat.money(l.amount() == null ? BigDecimal.ZERO : l.amount()))).append("</td></tr>");
            }
            b.append("</tbody></table>");
        }

        b.append(fineprint(List.of(
                "These are the figures " + or(employer.name(), "your employer") + " reports to SARS for this period, by SARS source code. "
                        + "Keep this certificate with your tax records: you need it for your income tax return, and SARS will usually show "
                        + "the same figures on your return.",
                "Produced from the employer's payroll. It is not SARS's printed form. If a figure is wrong, ask your employer for a "
                        + "corrected certificate rather than changing it on your return.")));

        String footer = or(employer.name(), "") + "  ·  " + type + " " + or(c.certificateNumber(), "") + "  ·  " + or(c.employeeName(), "") + "  ·  Confidential";
        return page(type + " " + c.taxYear() + " " + or(c.employeeNumber(), ""), brand, footer, cancelled ? "CANCELLED" : null,
                ".data tr.totalrow td { background: #F4F6F9; }", b.toString());
    }
}
