package za.co.handyflow.platform.payrollbureau.application.internal;

import com.lowagie.text.*;
import com.lowagie.text.Font;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClient;
import za.co.handyflow.platform.payrollbureau.domain.model.PayEmployee;
import za.co.handyflow.platform.payrollbureau.domain.model.PayRun;
import za.co.handyflow.platform.payrollbureau.domain.model.Payslip;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules.Design;

import java.awt.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import com.lowagie.text.Image;

/**
 * Payroll Bureau's own payslip PDF — deliberately NOT a reuse of
 * hr.PayslipPdfGenerator, mirroring the same reasoning
 * SecurityGuardPayStatementPdfService already established for not
 * force-reusing across an isolated module boundary (hr may not be
 * depended on — see PayrollBureauEngine's own class Javadoc for the
 * full rationale, now backed by a real passing parity test).
 * <p>
 * Built on OpenPDF (com.lowagie.text), matching the majority precedent
 * in this codebase (RecruiterPdfGenerator, AccFeeNotePdfGenerator,
 * CreativePdfGenerator) — deliberately NOT itext7-core, which carries a
 * real AGPL-unless-commercially-licensed flag already documented
 * elsewhere in this codebase (BookingConfirmationPdfService's own
 * Javadoc).
 * <p>
 * UPDATED: logo + client address support — the third real EvidenceFacade
 * consumer. logoBytes is genuinely optional: null (no logo attached) or
 * a corrupt/unsupported image both degrade gracefully to the original
 * text-only header, never throw and block the whole payslip.
 */
@Component
public class PayBureauPayslipPdfGenerator {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy");

    /** The look every client has until a design is saved. */
    public byte[] generate(Payslip payslip, PayEmployee employee, PayRun payRun, PayClient client, byte[] logoBytes) {
        return generate(payslip, employee, payRun, client, logoBytes, java.util.List.of());
    }

    public byte[] generate(Payslip payslip, PayEmployee employee, PayRun payRun, PayClient client, byte[] logoBytes,
                           java.util.List<za.co.handyflow.platform.payrollbureau.domain.model.PayslipLine> lines) {
        return generate(payslip, employee, payRun, client, logoBytes, lines, DesignRules.defaults(), java.util.List.of());
    }

    /**
     * Component lines (overtime, bonus, reimbursements, loan repayments) are printed under earnings and deductions.
     * The design changes the look and the optional sections only; earnings, deductions and net pay always print.
     *
     * @param leaveLines one text line per kind of leave, such as "Annual leave: 5.5 days"; printed only when the design asks for leave balances
     */
    public byte[] generate(Payslip payslip, PayEmployee employee, PayRun payRun, PayClient client, byte[] logoBytes,
                           java.util.List<za.co.handyflow.platform.payrollbureau.domain.model.PayslipLine> lines,
                           Design design, java.util.List<String> leaveLines) {
        Styles st = new Styles(design);
        Document doc = new Document(st.page(), 40, 40, 50, 50);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();

            // Logo is genuinely optional. A bad or unsupported image degrades to the text-only header rather than blocking the payslip.
            addLogo(doc, logoBytes);

            doc.add(new Paragraph(client.getTradingName(), st.title));
            if (client.getAddress() != null && !client.getAddress().isBlank()) {
                doc.add(new Paragraph(client.getAddress(), st.label));
            }
            doc.add(new Paragraph("PAYSLIP", st.header));
            doc.add(new Paragraph(" "));

            PdfPTable refTable = new PdfPTable(2);
            refTable.setWidthPercentage(100);
            addRow(refTable, st, "Employee", employee.getFirstName() + " " + employee.getLastName());
            addRow(refTable, st, "Employee Number", employee.getEmployeeNumber());
            addRow(refTable, st, "Pay Period", payRun.getPeriodStart().format(DATE_FMT) + " – " + payRun.getPeriodEnd().format(DATE_FMT));
            addRow(refTable, st, "Pay Date", payRun.getPayDate().format(DATE_FMT));
            addRow(refTable, st, "Tax Year", String.valueOf(payslip.getTaxYear()));
            if (design.bankDetails()) {
                String masked = DesignRules.maskAccount(employee.getBankAccountNumber());
                if (masked != null) addRow(refTable, st, "Paid into", (employee.getBankName() != null ? employee.getBankName() + " " : "") + masked);
            }
            doc.add(refTable);
            doc.add(new Paragraph(" "));

            doc.add(new Paragraph("Earnings", st.header));
            PdfPTable earnings = new PdfPTable(2);
            earnings.setWidthPercentage(100);
            addAmountRow(earnings, st, "Gross Salary", payslip.getGrossSalary());
            addAmountRow(earnings, st, "Travel Allowance", payslip.getTravelAllowance());
            for (var l : lines) {
                if (!"DEDUCTION".equals(l.getRole())) addAmountRow(earnings, st, l.getName(), l.getAmount());
            }
            addAmountRow(earnings, st, "Total Earnings", payslip.getTotalEarnings());
            doc.add(earnings);
            doc.add(new Paragraph(" "));

            doc.add(new Paragraph("Deductions", st.header));
            PdfPTable deductions = new PdfPTable(2);
            deductions.setWidthPercentage(100);
            addAmountRow(deductions, st, "PAYE", payslip.getPayeAmount());
            addAmountRow(deductions, st, "UIF (Employee)", payslip.getUifEmployee());
            addAmountRow(deductions, st, "Medical Aid", payslip.getMedicalAid());
            addAmountRow(deductions, st, "Pension", payslip.getPension());
            for (var l : lines) {
                if ("DEDUCTION".equals(l.getRole())) addAmountRow(deductions, st, l.getName(), l.getAmount());
            }
            addAmountRow(deductions, st, "Total Deductions", payslip.getTotalDeductions());
            doc.add(deductions);
            doc.add(new Paragraph(" "));

            // Net pay is the one figure that matters most: largest and bold
            PdfPTable netTable = new PdfPTable(2);
            netTable.setWidthPercentage(100);
            PdfPCell netLabel = new PdfPCell(new Phrase("NET PAY", st.total));
            netLabel.setBorder(Rectangle.TOP);
            netLabel.setPaddingTop(8);
            PdfPCell netValue = new PdfPCell(new Phrase(formatCurrency(payslip.getNetPay()), st.total));
            netValue.setBorder(Rectangle.TOP);
            netValue.setPaddingTop(8);
            netValue.setHorizontalAlignment(Element.ALIGN_RIGHT);
            netTable.addCell(netLabel);
            netTable.addCell(netValue);
            doc.add(netTable);
            doc.add(new Paragraph(" "));

            if (design.employerContributions()) {
                doc.add(new Paragraph("Employer Contributions (informational — not deducted from your pay)", st.label));
                PdfPTable employerTable = new PdfPTable(2);
                employerTable.setWidthPercentage(100);
                addAmountRow(employerTable, st, "UIF (Employer)", payslip.getUifEmployer());
                addAmountRow(employerTable, st, "SDL", payslip.getSdlAmount());
                doc.add(employerTable);
                doc.add(new Paragraph(" "));
            }

            if (design.leaveBalances() && !leaveLines.isEmpty()) {
                doc.add(new Paragraph("Leave balances", st.header));
                PdfPTable leave = new PdfPTable(1);
                leave.setWidthPercentage(100);
                for (String line : leaveLines) {
                    PdfPCell c = new PdfPCell(new Phrase(line, st.value));
                    c.setBorder(Rectangle.NO_BORDER);
                    leave.addCell(c);
                }
                doc.add(leave);
                doc.add(new Paragraph(" "));
            }

            doc.add(new Paragraph(
                    "Payroll processed by " + client.getTradingName() + "'s payroll bureau via HandyFlow."
                            + (design.taxReferences()
                            ? " PAYE Ref: " + (client.getPayeReference() != null ? client.getPayeReference() : "—")
                            + " · UIF Ref: " + (client.getUifReference() != null ? client.getUifReference() : "—") : ""),
                    st.label));
            if (design.footer() != null) doc.add(new Paragraph(design.footer(), st.label));

            doc.close();
            return out.toByteArray();
        } catch (DocumentException e) {
            throw new RuntimeException("Failed to generate payslip PDF for payslip=" + payslip.getId(), e);
        }
    }

    static void addLogo(Document doc, byte[] logoBytes) {
        if (logoBytes == null || logoBytes.length == 0) return;
        try {
            Image logo = Image.getInstance(logoBytes);
            logo.scaleToFit(140, 60);
            logo.setAlignment(Element.ALIGN_LEFT);
            doc.add(logo);
        } catch (Exception e) {
            // Not a valid or supported image: carry on as if no logo had been attached.
        }
    }

    /** Fonts and page size for one design. The accent colours the title and section headings. */
    static final class Styles {
        final Font title, header, label, value, total;
        private final Design design;

        Styles(Design design) {
            this.design = design;
            float base = DesignRules.baseSize(design.fontSize());
            Color accent = Color.decode(design.accent());
            title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, base + 6, accent);
            header = FontFactory.getFont(FontFactory.HELVETICA_BOLD, base + 1, accent);
            label = FontFactory.getFont(FontFactory.HELVETICA, base, Color.DARK_GRAY);
            value = FontFactory.getFont(FontFactory.HELVETICA, base);
            total = FontFactory.getFont(FontFactory.HELVETICA_BOLD, base + 2);
        }

        com.lowagie.text.Rectangle page() { return DesignRules.A5.equals(design.paper()) ? PageSize.A5 : PageSize.A4; }
    }

    private void addRow(PdfPTable table, Styles st, String label, String value) {
        PdfPCell labelCell = new PdfPCell(new Phrase(label, st.label));
        labelCell.setBorder(Rectangle.NO_BORDER);
        PdfPCell valueCell = new PdfPCell(new Phrase(value != null ? value : "—", st.value));
        valueCell.setBorder(Rectangle.NO_BORDER);
        valueCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(labelCell);
        table.addCell(valueCell);
    }

    private void addAmountRow(PdfPTable table, Styles st, String label, BigDecimal amount) {
        addRow(table, st, label, formatCurrency(amount));
    }

    static String formatCurrency(BigDecimal amount) {
        if (amount == null) amount = BigDecimal.ZERO;
        return "R " + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
