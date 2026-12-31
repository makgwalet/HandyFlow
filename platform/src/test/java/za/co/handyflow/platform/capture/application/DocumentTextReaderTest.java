package za.co.handyflow.platform.capture.application;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Reading supplier invoices with PDFBox gives the fields the iText reader gave. */
class DocumentTextReaderTest {

    private final DocumentTextReader reader = new DocumentTextReader();

    private interface Drawing { void on(PDPageContentStream c) throws IOException; }

    private static byte[] pdf(int pages, String password, Drawing d) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 0; i < pages; i++) {
                PDPage p = new PDPage();
                doc.addPage(p);
                try (PDPageContentStream c = new PDPageContentStream(doc, p)) { d.on(c); }
            }
            if (password != null) doc.protect(new StandardProtectionPolicy("owner", password, new AccessPermission()));
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static void put(PDPageContentStream c, float x, float y, String text) throws IOException {
        c.beginText();
        c.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
        c.newLineAtOffset(x, y);
        c.showText(text);
        c.endText();
    }

    @Test void aLabelAndItsFigureAreReadTogetherAndTheSupplierStaysApartFromTheHeadingBesideIt() throws IOException {
        byte[] b = pdf(1, null, c -> {
            put(c, 480, 500, "R 12 592.50");           // drawn before its label, far to the right
            put(c, 300, 500, "Total due");
            put(c, 300, 520, "VAT");
            put(c, 480, 520, "R 1 642.50");
            put(c, 400, 746, "TAX INVOICE");            // four points above the supplier's name
            put(c, 50, 742, "Sample Fuel Supplies (Pty) Ltd");
            put(c, 50, 725, "VAT No: 4000000000");
            put(c, 400, 710, "Invoice No:");
            put(c, 480, 710, "INV-10023");
            put(c, 400, 695, "Invoice Date: 14/12/2026");
        });
        CaptureRules.Found f = CaptureRules.parse(reader.read(b), LocalDate.of(2026, 12, 31));
        assertEquals("Sample Fuel Supplies (Pty) Ltd", f.supplierName());
        assertEquals("INV-10023", f.documentNumber());
        assertEquals(LocalDate.of(2026, 12, 14), f.documentDate());
        assertEquals(new BigDecimal("12592.50"), f.total());
        assertEquals(new BigDecimal("1642.50"), f.vatAmount());
        assertEquals("4000000000", f.supplierVatNumber());
    }

    @Test void onlyTheFirstFivePagesAreRead() throws IOException {
        assertEquals(5, reader.read(pdf(7, null, c -> put(c, 50, 700, "Total"))).split("Total", -1).length - 1);
    }

    @Test void aLockedBrokenOrForeignFileGivesNoTextAndNoError() throws IOException {
        assertEquals("", reader.read(pdf(1, "secret", c -> put(c, 50, 700, "Total"))));
        assertEquals("", reader.read("%PDF-1.4 broken".getBytes(StandardCharsets.US_ASCII)));
        assertEquals("", reader.read("not a pdf".getBytes(StandardCharsets.US_ASCII)));
        assertEquals("", reader.read(null));
    }
}
