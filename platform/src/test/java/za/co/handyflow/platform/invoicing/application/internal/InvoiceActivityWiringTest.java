package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source scan: the activity query is tenant-scoped, read-only and behind INVOICE_READ. */
class InvoiceActivityWiringTest {
    private static String read(String rel) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/" + rel));
    }

    @Test void everyQueryIsScopedToTheTenant() throws Exception {
        String s = read("application/internal/InvoiceActivityService.java");
        assertEquals(5, s.split("tenant_id = \\?", -1).length - 1);
        assertFalse(s.contains("INSERT") || s.contains("UPDATE ") || s.contains("DELETE"));
        assertTrue(s.contains("@Transactional(readOnly = true)"));
    }

    @Test void aMissingInvoiceIs404NotAnEmptyList() throws Exception {
        assertTrue(read("application/internal/InvoiceActivityService.java").contains("ResourceNotFoundException(\"Invoice\""));
    }

    @Test void theEndpointNeedsInvoiceRead() throws Exception {
        String c = read("api/InvoiceActivityController.java");
        assertTrue(c.contains("/invoices/{id}/activity"));
        assertTrue(c.contains("hasAuthority('INVOICE_READ')"));
    }
}
