package za.co.handyflow.platform.shared.document;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class DocumentBrandingTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};

    private static String uri(String mime, byte[] bytes) {
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    @Test void knownColourMapsToItsAccentAndUnknownFallsBackToNavy() {
        assertEquals("#0F5E9C", DocumentBranding.of("A", "ocean", null, null, true).accent());
        assertEquals("#1B3A6B", DocumentBranding.of("A", "PINK", null, null, true).accent());
        assertEquals("#1B3A6B", DocumentBranding.of("A", null, null, null, true).accent());
    }

    @Test void cssContainsOnlyValidatedHex() {
        String css = DocumentBranding.of("A", "TEAL", null, null, true).css();
        assertTrue(css.contains("#0D9488"));
        assertFalse(css.contains("<"));
    }

    @Test void tintIsLighterThanTheColour() {
        assertEquals("#F3F6FA".length(), DocumentBranding.tint("#0F5E9C", 0.92).length());
        assertEquals("#FFFFFF", DocumentBranding.tint("#123456", 1.0));
        assertEquals("#123456", DocumentBranding.tint("#123456", 0.0));
    }

    @Test void pngDataUriIsAccepted() {
        assertEquals(uri("image/png", PNG), DocumentBranding.safeLogo(uri("image/png", PNG)));
    }

    @Test void mimeIsTakenFromTheBytesNotTheClaim() {
        // Claims to be JPEG, is a PNG: re-labelled as PNG.
        assertTrue(DocumentBranding.safeLogo(uri("image/jpeg", PNG)).startsWith("data:image/png;"));
    }

    @Test void svgUrlsAndGarbageAreRejected() {
        assertNull(DocumentBranding.safeLogo("https://evil.example/logo.png"));
        assertNull(DocumentBranding.safeLogo("file:///etc/passwd"));
        assertNull(DocumentBranding.safeLogo(uri("image/svg+xml", "<svg onload=x/>".getBytes())));
        assertNull(DocumentBranding.safeLogo("data:image/png;base64,@@@@"));
        assertNull(DocumentBranding.safeLogo("data:image/png,rawtext"));
        assertNull(DocumentBranding.safeLogo(null));
    }

    @Test void oversizeLogoIsRejected() {
        byte[] big = new byte[2_000_001];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        assertNull(DocumentBranding.safeLogo(uri("image/png", big)));
    }

    @Test void blankCompanyNameGetsAPlaceholder() {
        assertEquals("Company", DocumentBranding.of(" ", null, null, null, true).companyName());
    }

    @Test void moneyUsesSouthAfricanGrouping() {
        assertEquals("R 38 199.15", DocumentFormat.money(new BigDecimal("38199.15")));
        assertEquals("R 0.00", DocumentFormat.money(null));
        assertEquals("−R 5 000.00", DocumentFormat.money(new BigDecimal("-5000")));
        assertEquals("R 0.01", DocumentFormat.money(new BigDecimal("0.005")));
    }

    @Test void quantitiesAndPercentagesDropTrailingZeros() {
        assertEquals("12", DocumentFormat.qty(new BigDecimal("12.000")));
        assertEquals("1.5", DocumentFormat.qty(new BigDecimal("1.50")));
        assertEquals("100", DocumentFormat.qty(new BigDecimal("1E+2")));
        assertEquals("15%", DocumentFormat.percent(new BigDecimal("15.00")));
        assertEquals("0%", DocumentFormat.percent(BigDecimal.ZERO));
    }

    @Test void datesAreWrittenInFull() {
        assertEquals("23 November 2026", DocumentFormat.date(LocalDate.of(2026, 11, 23)));
        assertEquals("", DocumentFormat.date(null));
    }
}
