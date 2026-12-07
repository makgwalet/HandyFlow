package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fuel.domain.model.FuelDelivery;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FuelDeliveryReceiptModelTest {
    private static final TenantId T = TenantId.of(UUID.randomUUID());
    /** A real 1x1 PNG. */
    private static final byte[] PNG = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==");

    private static String n(String s) { return s.replace(' ', ' '); }

    private static FuelDelivery delivered(String signatureRef, boolean onBehalf) {
        FuelDelivery d = FuelDelivery.create(T, UUID.randomUUID(), UUID.randomUUID(), Map.of("street", "1 Main Rd", "city", "Beaufort West", "suburb", " "),
                "diesel", new BigDecimal("1000"), new BigDecimal("22.50"), Instant.now(), "Sipho", "CA 123");
        d.complete(new BigDecimal("990"), "Thabo", "ID-7", new BigDecimal("100"), new BigDecimal("1090"), onBehalf, onBehalf ? "Boer Transport" : null, signatureRef);
        d.assignReceiptNumber("FDR-0042");
        return d;
    }

    @Test @DisplayName("signature helper accepts a real PNG or JPEG only, and refuses WebP, junk, empty and oversized")
    void signatureTypes() {
        assertTrue(FuelSignatureImage.dataUri(PNG).startsWith("data:image/png;base64,"));
        byte[] jpg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};
        assertTrue(FuelSignatureImage.dataUri(jpg).startsWith("data:image/jpeg;base64,"));
        byte[] webp = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
        assertNull(FuelSignatureImage.dataUri(webp));
        assertNull(FuelSignatureImage.dataUri("<svg onload=alert(1)/>".getBytes()));
        assertNull(FuelSignatureImage.dataUri(new byte[3]));
        assertNull(FuelSignatureImage.dataUri(null));
        byte[] big = new byte[FuelSignatureImage.MAX_BYTES + 1];
        System.arraycopy(PNG, 0, big, 0, 8);
        assertNull(FuelSignatureImage.dataUri(big));
    }

    @Test @DisplayName("a drawable signature is drawn; the figures and wording are right")
    void drawn() {
        var m = FuelDeliveryReceiptModel.of(delivered("ref", false), "Karoo Fuels", "4123456789", PNG);
        assertTrue(m.hasSignatureImage());
        assertFalse(m.signatureOnFile());
        assertEquals("FDR-0042", m.receiptNumber());
        assertEquals("DIESEL", m.fuelType());
        assertEquals("1 Main Rd, Beaufort West", m.site());
        assertEquals("1 000.0 L", n(m.litresOrdered()));
        assertEquals("990.0 L", n(m.litresDelivered()));
        assertEquals("R 22.50", n(m.price()));
        assertEquals("R 22 275.00", n(m.total()));
        assertTrue(m.hasMeters());
        assertFalse(m.hasOnBehalf());
        assertTrue(m.hasVat());
    }

    @Test @DisplayName("a signature that exists but cannot be drawn says so; one that was never captured or cannot be read leaves an empty line")
    void signatureStates() {
        byte[] webp = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
        var onFile = FuelDeliveryReceiptModel.of(delivered("ref", false), "K", null, webp);
        assertFalse(onFile.hasSignatureImage());
        assertTrue(onFile.signatureOnFile());
        var unreadable = FuelDeliveryReceiptModel.of(delivered("ref", false), "K", null, null);
        assertFalse(unreadable.signatureOnFile(), "the store could not return it, so we do not claim it is on file");
        var never = FuelDeliveryReceiptModel.of(delivered(null, false), "K", null, null);
        assertFalse(never.hasSignatureImage());
        assertFalse(never.signatureOnFile());
        assertFalse(never.hasVat());
    }

    @Test @DisplayName("signing on behalf is shown with who for")
    void onBehalf() {
        assertEquals("Boer Transport", FuelDeliveryReceiptModel.of(delivered(null, true), "K", null, null).onBehalfOf());
    }

    /** Runs the real engine (Thymeleaf + OpenHTMLtoPDF); needs the Maven build. */
    @Test @DisplayName("the real template renders with and without a signature image, and escapes receiver text")
    void rendersWithTheRealEngine() {
        FuelDelivery d = FuelDelivery.create(T, UUID.randomUUID(), UUID.randomUUID(), Map.of(), "diesel", new BigDecimal("100"), new BigDecimal("20"), Instant.now(), null, null);
        d.complete(new BigDecimal("100"), "<b>Thabo</b>", null, null, null, false, null, "ref");
        d.assignReceiptNumber("FDR-1");
        var r = new HtmlPdfDocumentRenderer();
        var brand = DocumentBranding.of("Karoo", "NAVY", null, null, true);
        Map<String, Object> withSig = Map.of("doc", FuelDeliveryReceiptModel.of(d, "Karoo", "4123456789", PNG), "brand", brand);
        assertTrue(r.html("fuel-delivery-receipt", withSig).contains("&lt;b&gt;Thabo&lt;/b&gt;"));
        byte[] pdf = r.pdf("fuel-delivery-receipt", withSig);
        assertEquals("%PDF", new String(pdf, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1));
        assertTrue(r.pdf("fuel-delivery-receipt", Map.of("doc", FuelDeliveryReceiptModel.of(d, "Karoo", null, null), "brand", brand)).length > 500);
    }
}
