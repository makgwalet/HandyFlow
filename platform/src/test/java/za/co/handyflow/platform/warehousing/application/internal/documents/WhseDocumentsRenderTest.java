package za.co.handyflow.platform.warehousing.application.internal.documents;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.warehousing.application.internal.documents.WhseSamples.*;

/** Prints all five documents with the real PDF engine. The files are kept in {@code target/whse-samples} to look at. */
class WhseDocumentsRenderTest {

    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();

    private PDDocument print(String name, String html) throws Exception {
        byte[] pdf = renderer.pdf("whse-document", Map.of("html", html));
        Path dir = Files.createDirectories(Path.of("target", "whse-samples"));
        Files.write(dir.resolve(name + ".pdf"), pdf);
        return Loader.loadPDF(pdf);
    }

    private static String text(PDDocument doc) throws Exception { return new PDFTextStripper().getText(doc).replace('\u00A0', ' '); }

    private static String scan(PDDocument doc) throws Exception {
        return new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(new PDFRenderer(doc).renderImageWithDPI(0, 203))))).getText();
    }

    @Test
    void invoice() throws Exception {
        try (PDDocument doc = print("invoice", WhseDocuments.invoice(BRAND, VAT_CO, invoice("APPROVED", "150.00", "0", "810.00"), TODAY, "26 Dec 2026"))) {
            assertTrue(text(doc).contains("Tax invoice"));
            assertTrue(text(doc).contains("R 1 150.00"));
        }
    }

    @Test
    @DisplayName("a small packing slip and its receipt panel fit one page, and the order barcode scans")
    void packingSlip() throws Exception {
        try (PDDocument doc = print("packing-slip", WhseDocuments.packingSlip(BRAND, CO, slip("SHIPPED", true), ZONE, "26 Dec 2026"))) {
            assertEquals(1, doc.getNumberOfPages());
            assertEquals("PO-88164", scan(doc));
        }
    }

    @Test
    void manifestAndStatementAreLandscape() throws Exception {
        try (PDDocument m = print("manifest", WhseDocuments.manifest(BRAND, CO, manifest("LOADING"), ZONE, "26 Dec 2026"));
             PDDocument s = print("stock-statement", WhseDocuments.stockStatement(BRAND, CO, stock(), "26 Dec 2026"))) {
            assertTrue(m.getPage(0).getMediaBox().getWidth() > m.getPage(0).getMediaBox().getHeight());
            assertTrue(s.getPage(0).getMediaBox().getWidth() > s.getPage(0).getMediaBox().getHeight());
        }
    }

    @Test
    @DisplayName("the label is one 100 x 150 mm page even with long text, and its barcode scans")
    void label() throws Exception {
        try (PDDocument doc = print("package-label", WhseDocuments.packageLabel(label("PURCHASE-ORDER-2026-0000881-AB", "Bay 3\nBasement\n1 Road\nRidge\nDurban\n4319", HAZARDOUS)))) {
            assertEquals(1, doc.getNumberOfPages());
            assertEquals(283.5, doc.getPage(0).getMediaBox().getWidth(), 1.0);
            assertEquals(425.2, doc.getPage(0).getMediaBox().getHeight(), 1.0);
            assertEquals("PURCHASE-ORDER-2026-0000881-AB-P2", scan(doc));
        }
    }
}
