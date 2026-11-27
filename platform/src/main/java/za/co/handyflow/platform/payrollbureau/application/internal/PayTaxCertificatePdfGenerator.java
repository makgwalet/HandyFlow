package za.co.handyflow.platform.payrollbureau.application.internal;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.payrollbureau.application.internal.PayBureauPayslipPdfGenerator.Styles;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClient;
import za.co.handyflow.platform.payrollbureau.domain.model.PayEmployee;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules.Design;
import za.co.handyflow.platform.payrollbureau.dto.PayEmp501Dtos.CertificateResponse;
import za.co.handyflow.platform.payrollbureau.dto.PayEmp501Dtos.LineResponse;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.Map;

/**
 * The employee's copy of an IRP5 or IT3(a), in the client's design. It carries the figures the bureau worked out.
 * It is not the certificate SARS issues or accepts, and it says so on the page.
 */
@Component
public class PayTaxCertificatePdfGenerator {

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("3601", "Income: salary or wages"), Map.entry("3602", "Income: non-taxable"), Map.entry("3606", "Income: commission"),
            Map.entry("3607", "Income: overtime"), Map.entry("3701", "Income: travel allowance"),
            Map.entry("4001", "Pension fund contributions"), Map.entry("4005", "Medical scheme contributions"));

    public byte[] generate(CertificateResponse c, PayClient client, PayEmployee employee, String periodLabel, byte[] logoBytes, Design design) {
        Styles st = new Styles(design);
        Document doc = new Document(st.page(), 40, 40, 50, 50);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            PayBureauPayslipPdfGenerator.addLogo(doc, logoBytes);
            doc.add(new Paragraph(client.getTradingName(), st.title));
            if (client.getAddress() != null && !client.getAddress().isBlank()) doc.add(new Paragraph(client.getAddress(), st.label));
            doc.add(new Paragraph("TAX CERTIFICATE, EMPLOYEE COPY (" + c.type() + ")", st.header));
            doc.add(new Paragraph(periodLabel, st.label));
            doc.add(new Paragraph(" "));

            PdfPTable who = new PdfPTable(2);
            who.setWidthPercentage(100);
            row(who, st, "Employee", c.employeeName());
            if (employee != null) {
                row(who, st, "Employee number", employee.getEmployeeNumber());
                row(who, st, "ID or passport number", employee.getIdNumber());
                row(who, st, "Income tax reference number", employee.getTaxNumber());
            }
            if (design.taxReferences()) row(who, st, "Employer PAYE reference", client.getPayeReference());
            doc.add(who);
            doc.add(new Paragraph(" "));

            doc.add(new Paragraph("Income", st.header));
            PdfPTable income = new PdfPTable(2);
            income.setWidthPercentage(100);
            for (LineResponse l : c.income()) amount(income, st, l.code() + "  " + LABELS.getOrDefault(l.code(), "Income"), l.amount());
            amount(income, st, "3696  Total non-taxable income", c.nonTaxable3696());
            amount(income, st, "3699  Gross taxable income", c.grossTaxable3699());
            doc.add(income);
            doc.add(new Paragraph(" "));

            if (!c.deductions().isEmpty()) {
                doc.add(new Paragraph("Deductions", st.header));
                PdfPTable ded = new PdfPTable(2);
                ded.setWidthPercentage(100);
                for (LineResponse l : c.deductions()) amount(ded, st, l.code() + "  " + LABELS.getOrDefault(l.code(), "Deduction"), l.amount());
                doc.add(ded);
                doc.add(new Paragraph(" "));
            }

            doc.add(new Paragraph("Tax and levies", st.header));
            PdfPTable tax = new PdfPTable(2);
            tax.setWidthPercentage(100);
            amount(tax, st, "4102  PAYE deducted", c.paye4102());
            amount(tax, st, "4141  UIF (employee and employer)", c.uif4141());
            amount(tax, st, "4142  SDL", c.sdl4142());
            amount(tax, st, "4149  Total tax, UIF and SDL", c.total4149());
            doc.add(tax);
            doc.add(new Paragraph(" "));

            doc.add(new Paragraph("This is the employee copy prepared by " + client.getTradingName() + "'s payroll bureau from its payroll records. "
                    + "It is not the tax certificate that SARS issues, and it does not replace it.", st.label));
            if (design.footer() != null) doc.add(new Paragraph(design.footer(), st.label));
            doc.close();
            return out.toByteArray();
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not build the tax certificate copy", e);
        }
    }

    private void row(PdfPTable t, Styles st, String label, String value) {
        PdfPCell l = new PdfPCell(new Phrase(label, st.label));
        l.setBorder(Rectangle.NO_BORDER);
        PdfPCell v = new PdfPCell(new Phrase(value == null || value.isBlank() ? "—" : value, st.value));
        v.setBorder(Rectangle.NO_BORDER);
        v.setHorizontalAlignment(Element.ALIGN_RIGHT);
        t.addCell(l); t.addCell(v);
    }

    private void amount(PdfPTable t, Styles st, String label, BigDecimal amount) {
        row(t, st, label, PayBureauPayslipPdfGenerator.formatCurrency(amount));
    }
}
