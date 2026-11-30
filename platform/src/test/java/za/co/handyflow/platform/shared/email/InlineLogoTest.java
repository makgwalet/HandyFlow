package za.co.handyflow.platform.shared.email;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class InlineLogoTest {

    private static String uri(String type, byte[] b) { return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(b); }

    @Test void aSmallPngIsUnpacked() {
        InlineLogo l = InlineLogo.parse(uri("image/png", new byte[]{1, 2, 3}));
        assertNotNull(l);
        assertEquals("image/png", l.contentType());
        assertEquals(3, l.bytes().length);
    }

    @Test void svgOtherTypesAndJunkAreNotSent() {
        assertNull(InlineLogo.parse(uri("image/svg+xml", new byte[]{1})));
        assertNull(InlineLogo.parse(uri("text/html", new byte[]{1})));
        assertNull(InlineLogo.parse("https://x.co/logo.png"));
        assertNull(InlineLogo.parse("data:image/png;base64,@@@"));
        assertNull(InlineLogo.parse("data:image/png,plain"));
        assertNull(InlineLogo.parse(null));
        assertNull(InlineLogo.parse(uri("image/png", new byte[0])));
    }

    @Test void aLargeImageIsLeftOut() {
        assertNull(InlineLogo.parse(uri("image/jpeg", new byte[300_001])));
        assertNotNull(InlineLogo.parse(uri("image/jpeg", new byte[300_000])));
    }
}
