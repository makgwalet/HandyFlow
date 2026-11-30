package za.co.handyflow.platform.shared.document;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceDocumentModel;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceFacts;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs the real engine (Thymeleaf + OpenHTMLtoPDF). Needs the two libraries on the classpath, so it runs in the
 * Maven build, not in a stripped-down harness. It is the first thing to check after pulling this change.
 */
class HtmlPdfDocumentRendererTest {

    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();

    private Map<String, Object> model(String notes) {
        var items = List.of(new InvoiceFacts.Item("Geyser <b>x</b>", "each", new BigDecimal("1"), new BigDecimal("100"),
                new BigDecimal("15"), new BigDecimal("100"), new BigDecimal("15")));
        var f = new InvoiceFacts(null, "INV-1", InvoiceStatus.ISSUED, "Job", notes, new BigDecimal("100"), new BigDecimal("15"),
                new BigDecimal("115"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("115"),
                "Wendy", null, null, items);
        var t = new TenantDetails(UUID.randomUUID(), "Mokoena", "m", "4123456789", null, null, Map.of(), null,
                null, null, null, null, null, null, null);
        return Map.of("doc", InvoiceDocumentModel.build(f, t, null, LocalDate.of(2026, 11, 23), LocalDate.of(2026, 12, 23)),
                "brand", DocumentBranding.of("Mokoena", "OCEAN", null, null, true));
    }

    @Test void htmlEscapesTenantTextSoItCannotInjectMarkup() {
        String html = renderer.html("invoice", model("<script>alert(1)</script>"));
        assertFalse(html.contains("<script>alert"));
        assertTrue(html.contains("&lt;script&gt;"));
        assertTrue(html.contains("&lt;b&gt;x&lt;/b&gt;"));
    }

    @Test void pdfIsProducedForEveryInvoiceFixture() {
        byte[] pdf = renderer.pdf("invoice", model("Thank you"));
        assertTrue(pdf.length > 1000);
        assertEquals("%PDF", new String(pdf, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1));
    }

    @Test void unknownTemplateFailsWithADocumentException() {
        assertThrows(DocumentRenderException.class, () -> renderer.html("nope", Map.of()));
    }
}
