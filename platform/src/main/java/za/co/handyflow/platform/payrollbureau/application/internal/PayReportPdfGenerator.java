package za.co.handyflow.platform.payrollbureau.application.internal;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.payrollbureau.dto.PayReportDtos.Column;
import za.co.handyflow.platform.payrollbureau.dto.PayReportDtos.Report;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Any report as a landscape A4 table. Built on OpenPDF, like the payslip PDF. */
@Component
public class PayReportPdfGenerator {

    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15);
    private static final Font SUB = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
    private static final Font HEAD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, Color.WHITE);
    private static final Font CELL = FontFactory.getFont(FontFactory.HELVETICA, 8);
    private static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8);
    private static final Font NOTE = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, Color.DARK_GRAY);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    public byte[] render(Report r) {
        Document doc = new Document(PageSize.A4.rotate(), 28, 28, 28, 28);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            doc.add(new Paragraph(r.title(), TITLE));
            if (r.subtitle() != null && !r.subtitle().isBlank()) doc.add(new Paragraph(r.subtitle(), SUB));
            doc.add(new Paragraph(" ", SUB));
            List<Column> cols = r.columns();
            if (cols.isEmpty()) { doc.close(); return out.toByteArray(); }
            PdfPTable table = new PdfPTable(cols.size());
            table.setWidthPercentage(100);
            table.setHeaderRows(1);
            for (Column c : cols) {
                PdfPCell h = new PdfPCell(new Phrase(c.label(), HEAD));
                h.setBackgroundColor(new Color(0x1f, 0x3a, 0x5f));
                h.setPadding(4);
                h.setHorizontalAlignment(isNumeric(c) ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
                table.addCell(h);
            }
            for (List<Object> row : r.rows()) addRow(table, cols, row, CELL);
            if (r.totals() != null) addRow(table, cols, r.totals(), BOLD);
            if (r.rows().isEmpty()) {
                PdfPCell empty = new PdfPCell(new Phrase("Nothing to show for these choices.", CELL));
                empty.setColspan(cols.size()); empty.setPadding(6);
                table.addCell(empty);
            }
            doc.add(table);
            for (String n : r.notes()) doc.add(new Paragraph(n, NOTE));
            doc.close();
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not build the report PDF", e);
        }
        return out.toByteArray();
    }

    private void addRow(PdfPTable table, List<Column> cols, List<Object> row, Font font) {
        for (int i = 0; i < cols.size(); i++) {
            Object v = i < row.size() ? row.get(i) : null;
            PdfPCell cell = new PdfPCell(new Phrase(format(cols.get(i), v), font));
            cell.setPadding(3);
            cell.setHorizontalAlignment(isNumeric(cols.get(i)) ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
            table.addCell(cell);
        }
    }

    private boolean isNumeric(Column c) { return "money".equals(c.type()) || "number".equals(c.type()) || "days".equals(c.type()); }

    static String format(Column c, Object v) {
        if (v == null) return "";
        switch (c.type()) {
            case "money": return v instanceof BigDecimal b ? String.format(Locale.ENGLISH, "R %,.2f", b).replace(',', ' ') : v.toString();
            case "date": return v instanceof LocalDate d ? d.format(DATE) : v.toString();
            default: return v.toString();
        }
    }
}
