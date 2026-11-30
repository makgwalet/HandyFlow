package za.co.handyflow.platform.security.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class InvoicingWebhookTest {

    @Test void invoiceIssuedBody() {
        String j = InvoicingWebhookRules.json(InvoicingWebhookRules.INVOICE_ISSUED, Instant.parse("2026-11-05T10:00:00Z"),
                InvoicingWebhookRules.invoiceIssued("id-1", "INV-1", null, new BigDecimal("100"), new BigDecimal("15"), new BigDecimal("115.5")));
        assertEquals("{\"event\":\"INVOICE_ISSUED\",\"occurredAt\":\"2026-11-05T10:00:00Z\",\"data\":{\"invoiceId\":\"id-1\",\"invoiceNumber\":\"INV-1\",\"customerId\":null,"
                + "\"subtotal\":100.00,\"vatTotal\":15.00,\"total\":115.50}}", j);
    }

    @Test void textIsEscaped() {
        String j = InvoicingWebhookRules.json("X", null, InvoicingWebhookRules.receipt("r", "R\"1", null, BigDecimal.ONE, null, "line1\nline2\\", null));
        assertTrue(j.contains("\"receiptNumber\":\"R\\\"1\""));
        assertTrue(j.contains("line1\\nline2\\\\"));
        assertTrue(j.contains("\"occurredAt\":null"));
    }

    @Test void eventNamesAreDistinctAndListed() {
        assertEquals(5, InvoicingWebhookRules.EVENTS.size());
        assertEquals(5, new java.util.HashSet<>(InvoicingWebhookRules.EVENTS).size());
        for (String a : InvoicingWebhookRules.EVENTS)
            for (String b : InvoicingWebhookRules.EVENTS)
                if (!a.equals(b)) assertFalse(b.contains(a), a + " is inside " + b + ": the subscription match is a text search");
    }

    @Test void listenerSwallowsFailuresAndCoversEveryEvent() throws Exception {
        String l = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/security/application/internal/InvoicingWebhookListener.java"));
        for (String e : new String[]{"InvoiceIssuedEvent", "InvoicePaymentRecordedEvent", "InvoiceVoidedEvent", "CreditNoteIssuedEvent", "ReceiptRecordedEvent"})
            assertTrue(l.contains("on(" + e + " e)"), e);
        assertTrue(l.contains("catch (Exception"));
        String p = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/security/package-info.java"));
        assertTrue(p.contains("\"invoicing\""));
    }
}
