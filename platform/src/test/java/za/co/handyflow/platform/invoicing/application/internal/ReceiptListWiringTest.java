package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ReceiptListWiringTest {
    private static String read(String rel) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/" + rel));
    }

    @Test void theListIsReadOnlyAndCapped() throws Exception {
        String s = read("application/internal/ReceiptListService.java");
        assertTrue(s.contains("@Transactional(readOnly = true)"));
        assertTrue(s.contains("MAX_PAGE = 200"));
        assertFalse(s.contains("INSERT") || s.contains("UPDATE ") || s.contains("DELETE"));
        assertTrue(s.contains("ReceiptListRules.where(tenantId.getValue(), filter)"));
    }

    @Test void theEndpointNeedsInvoiceRead() throws Exception {
        String c = read("api/ReceiptController.java");
        int a = c.indexOf("@GetMapping(\"/receipts\")");
        assertTrue(a > 0);
        assertTrue(c.substring(a, a + 120).contains("hasAuthority('INVOICE_READ')"));
    }
}
