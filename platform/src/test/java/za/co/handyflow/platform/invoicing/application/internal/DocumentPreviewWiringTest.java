package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The preview pane's endpoints are read-only, permissioned like the PDFs and served with a locked-down policy; void details are returned. */
class DocumentPreviewWiringTest {

    private static final String M = "src/main/java/za/co/handyflow/platform/invoicing/";
    private static String read(String p) throws IOException { return Files.readString(Path.of(M + p)); }

    @Test void eachPreviewNeedsInvoiceReadAndReturnsLockedDownHtml() throws IOException {
        for (String[] c : new String[][]{{"api/InvoiceController.java", "generateInvoiceHtml("}, {"api/QuoteController.java", "generateQuoteHtml("}, {"api/CreditNoteController.java", "generateCreditNoteHtml("}}) {
            String s = read(c[0]);
            int i = s.indexOf("/preview\"");
            assertTrue(i > 0, c[0]);
            String m = s.substring(i, s.indexOf("}", s.indexOf(c[1], i)));
            assertTrue(m.contains("hasAuthority('INVOICE_READ')"), c[0]);
            assertTrue(m.contains("DocumentHtmlResponse.of("), c[0]);
        }
    }

    @Test void anUnissuedCreditNoteHasNoPreviewJustLikeItsPdf() throws IOException {
        String s = read("api/CreditNoteController.java");
        String m = s.substring(s.indexOf("/preview\""));
        assertTrue(m.contains("\"ISSUED\".equals(") && m.contains("NOT_ISSUED"));
    }

    @Test void thePolicyBlocksScriptsAndOutsideRequests() throws IOException {
        String s = read("api/DocumentHtmlResponse.java");
        assertTrue(s.contains("default-src 'none'"));
        assertFalse(s.contains("script-src"));
        assertTrue(s.contains("img-src data:"));
        assertTrue(s.contains("noStore()") && s.contains("nosniff"));
    }

    @Test void theInvoiceResponseCarriesTheVoidDetails() throws IOException {
        assertTrue(read("dto/InvoiceResponse.java").contains("Instant voidedAt") && read("dto/InvoiceResponse.java").contains("String voidReason"));
        assertTrue(read("application/internal/InvoiceQueryService.java").contains("inv.getVoidReason()"));
    }
}
