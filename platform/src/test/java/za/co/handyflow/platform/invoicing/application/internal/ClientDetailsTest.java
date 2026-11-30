package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.notifications.application.internal.channel.EmailLinkRules;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ClientDetailsTest {

    @Test void vatNumberChecks() {
        assertNull(ClientDetailsRules.problem("12 Main Road", "4123456789"));
        assertNull(ClientDetailsRules.problem("12 Main Road", "4123 456 789"));
        assertNull(ClientDetailsRules.problem(null, ""));
        assertNotNull(ClientDetailsRules.problem(null, "123"));
        assertNotNull(ClientDetailsRules.problem(null, "5123456789"));
    }

    @Test void addressLength() {
        assertNotNull(ClientDetailsRules.problem("x".repeat(501), null));
        assertNull(ClientDetailsRules.problem("x".repeat(500), null));
    }

    @Test void emailLinks() {
        assertEquals("http://localhost:5173/facilities/work-orders/1", EmailLinkRules.absoluteUrl("http://localhost:5173/", "/facilities/work-orders/1"));
        assertEquals("https://app.test/a", EmailLinkRules.absoluteUrl("https://app.test", "a"));
        assertEquals("https://other.test/x", EmailLinkRules.absoluteUrl("https://app.test", "https://other.test/x"));
        assertNull(EmailLinkRules.absoluteUrl("https://app.test", " "));
        assertNull(EmailLinkRules.absoluteUrl("", "/a"));
    }

    @Test void wiring() throws Exception {
        String inv = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/domain/model/Invoice.java"));
        assertTrue(inv.contains("walkin_client_vat_number"));
        String doc = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/application/internal/InvoiceDocumentModel.java"));
        assertTrue(doc.contains("invoice.walkinVatNumber()"));
        String tax = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/application/internal/TaxDocumentCheckService.java"));
        assertTrue(tax.contains("getWalkinClientVatNumber"));
        String sender = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/notifications/application/internal/channel/EmailChannelSender.java"));
        assertTrue(sender.contains("EmailLinkRules.absoluteUrl"));
        assertTrue(sender.contains("EmailTemplates.notification"));
        assertTrue(Files.readString(Path.of("src/main/resources/db/migration/V1004__invoice_walkin_vat_number.sql")).contains("walkin_client_vat_number"));
    }
}
