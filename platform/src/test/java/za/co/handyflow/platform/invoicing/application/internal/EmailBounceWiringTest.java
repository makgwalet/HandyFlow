package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source scan: bounces are tenant-scoped, stop automatic mail, and are shown on the invoice's email list. */
class EmailBounceWiringTest {
    private static String read(String rel) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/" + rel));
    }

    @Test void theOutboxDropsMailToABouncedAddress() throws Exception {
        String s = read("application/internal/EmailOutboxService.java");
        assertTrue(s.contains("if (blocked(tenantId, o.to()))"));
        assertTrue(s.contains("kind IN ('HARD','COMPLAINT')"));
        assertTrue(s.indexOf("blocked(tenantId, o.to())") < s.indexOf("INSERT INTO inv_email_outbox"), "checked before queuing");
    }

    @Test void theEmailListCarriesTheBounce() throws Exception {
        String s = read("application/internal/EmailOutboxService.java");
        assertTrue(s.contains("bounced_at, bounce_reason FROM inv_email_outbox"));
        assertTrue(s.contains("Instant bouncedAt, String bounceReason"));
    }

    @Test void everyBounceQueryIsScopedToTheTenant() throws Exception {
        String s = read("application/internal/EmailBounceService.java");
        assertEquals(4, s.split("tenant_id = \\?", -1).length - 1, "clear, check, list, and the outbox row it marks");
        assertTrue(s.contains("ON CONFLICT (tenant_id, email_lower)"));
        assertTrue(s.contains("status = 'SENT'"));
    }

    @Test void aHardBounceIsNotSoftenedByALaterSoftOne() throws Exception {
        assertTrue(read("application/internal/EmailBounceService.java").contains("kind IN ('HARD','COMPLAINT') AND EXCLUDED.kind = 'SOFT'"));
    }

    @Test void endpointsNeedInvoicePermissions() throws Exception {
        String c = read("api/EmailBounceController.java");
        assertEquals(1, c.split("hasAuthority\\('INVOICE_READ'\\)", -1).length - 1);
        assertEquals(2, c.split("hasAuthority\\('INVOICE_SEND'\\)", -1).length - 1);
    }
}
