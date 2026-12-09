package za.co.handyflow.platform.bookkeeping.application.internal;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookkeeping.application.internal.BkReportRules.Line;
import za.co.handyflow.platform.bookkeeping.application.internal.BkReportRules.Section;
import za.co.handyflow.platform.bookkeeping.domain.model.BkClient;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkClientRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import static za.co.handyflow.platform.bookkeeping.application.internal.BkReportFormat.figure;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkReportFormat.resultWord;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The three statements from {@link BkReportService} on paper: profit and loss, balance sheet and trial balance, with the same working-figures wording as the
 * screen. Nothing is added to the numbers; this only lays them out. Not a reporting-standard pack: no notes, no tax, no accountant's report.
 */
@Service
@RequiredArgsConstructor
public class BkReportPdfService {

    private final BkReportService reports;
    private final BkClientRepository clientRepository;

    static final String DISCLAIMER = "Working figures from posted journals only. They include no tax, accruals or depreciation unless those have been journalled, "
            + "and make no claim to follow any reporting standard. Draft journals are not included.";

    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenant, UUID clientId, LocalDate from, LocalDate to) {
        BkReportService.View view = reports.view(tenant, clientId, from, to);
        String name = clientRepository.findActiveById(tenant, clientId).map(BkClient::getTradingName).orElse("Client");
        var r = view.report();
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
            PdfWriter.getInstance(doc, out);
            doc.open();
            Font title = new Font(Font.HELVETICA, 18, Font.BOLD), head = new Font(Font.HELVETICA, 12, Font.BOLD);
            Font body = new Font(Font.HELVETICA, 10), bold = new Font(Font.HELVETICA, 10, Font.BOLD), small = new Font(Font.HELVETICA, 8);

            doc.add(new Paragraph(name, title));
            doc.add(new Paragraph("Profit and loss " + from + " to " + to + "; balance sheet and trial balance as at " + to, body));
            doc.add(new Paragraph(DISCLAIMER, small));
            if (view.draftJournalsInRange() > 0) {
                doc.add(new Paragraph(view.draftJournalsInRange() + " draft journal(s) dated up to " + to + " are not in these figures.", small));
            }
            doc.add(new Paragraph(" "));

            doc.add(new Paragraph("Profit and loss", head));
            PdfPTable pnl = two();
            section(pnl, "Revenue", r.pnl().revenue(), "Total revenue", body, bold);
            section(pnl, "Expenses", r.pnl().expenses(), "Total expenses", body, bold);
            row(pnl, resultWord(r.pnl().netProfit()), figure(r.pnl().netProfit().abs()), bold, bold);
            doc.add(pnl);
            doc.add(new Paragraph(" "));

            doc.add(new Paragraph("Balance sheet", head));
            PdfPTable bs = two();
            section(bs, "Assets", r.sheet().assets(), "Total assets", body, bold);
            section(bs, "Liabilities", r.sheet().liabilities(), "Total liabilities", body, bold);
            section(bs, "Equity", r.sheet().equity(), null, body, bold);
            row(bs, "Profit not yet closed to retained earnings", figure(r.sheet().unclosedProfit()), body, body);
            row(bs, "Total equity and liabilities", figure(r.sheet().totalEquityAndLiabilities()), bold, bold);
            doc.add(bs);
            if (!r.sheet().balanced()) doc.add(new Paragraph("The balance sheet does not balance. Check for an account with an unrecognised type, or an opening balance that has not been posted.", bold));
            doc.add(new Paragraph(" "));

            doc.add(new Paragraph("Trial balance", head));
            PdfPTable tb = new PdfPTable(new float[]{3f, 1f, 1f});
            tb.setWidthPercentage(100);
            tb.addCell(cell("Account", bold, Element.ALIGN_LEFT));
            tb.addCell(cell("Debit", bold, Element.ALIGN_RIGHT));
            tb.addCell(cell("Credit", bold, Element.ALIGN_RIGHT));
            for (var l : r.trial().rows()) {
                tb.addCell(cell(l.code() + " " + l.name(), body, Element.ALIGN_LEFT));
                tb.addCell(cell(l.debit().signum() == 0 ? "-" : figure(l.debit()), body, Element.ALIGN_RIGHT));
                tb.addCell(cell(l.credit().signum() == 0 ? "-" : figure(l.credit()), body, Element.ALIGN_RIGHT));
            }
            tb.addCell(cell("Total", bold, Element.ALIGN_LEFT));
            tb.addCell(cell(figure(r.trial().totalDebit()), bold, Element.ALIGN_RIGHT));
            tb.addCell(cell(figure(r.trial().totalCredit()), bold, Element.ALIGN_RIGHT));
            doc.add(tb);
            if (!r.trial().balanced()) doc.add(new Paragraph("The trial balance does not balance.", bold));
            doc.close();
            return out.toByteArray();
        } catch (DocumentException e) {
            throw new HandyFlowException("Could not create the report PDF.", HttpStatus.INTERNAL_SERVER_ERROR, "PDF_GENERATION_FAILED");
        }
    }

    private static PdfPTable two() {
        PdfPTable t = new PdfPTable(new float[]{4f, 1.2f});
        t.setWidthPercentage(100);
        return t;
    }

    private static void section(PdfPTable t, String heading, Section s, String totalLabel, Font body, Font bold) {
        row(t, heading, "", bold, bold);
        for (Line l : s.lines()) row(t, l.code() + " " + l.name(), figure(l.amount()), body, body);
        if (totalLabel != null) row(t, totalLabel, figure(s.total()), bold, bold);
    }

    private static void row(PdfPTable t, String label, String value, Font lf, Font vf) {
        t.addCell(cell(label, lf, Element.ALIGN_LEFT));
        t.addCell(cell(value, vf, Element.ALIGN_RIGHT));
    }

    private static PdfPCell cell(String text, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBorder(Rectangle.BOTTOM);
        c.setPadding(4);
        c.setHorizontalAlignment(align);
        return c;
    }
}
