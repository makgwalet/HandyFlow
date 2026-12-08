package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.FicaFileRules;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class FicaFileRulesTest {
    private static String b64(int... bytes) {
        byte[] b = new byte[bytes.length];
        for (int i = 0; i < b.length; i++) b[i] = (byte) bytes[i];
        return Base64.getEncoder().encodeToString(b);
    }

    @Test void realPdfPasses() {
        assertNull(FicaFileRules.contentProblem("application/pdf", b64('%', 'P', 'D', 'F', '-', '1', '.', '7', 10, 1, 2, 3)));
    }
    @Test void scriptPretendingToBePdfFails() {
        assertNotNull(FicaFileRules.contentProblem("application/pdf", b64('<', 's', 'c', 'r', 'i', 'p', 't', '>', 1, 2, 3, 4)));
    }
    @Test void pngJpegDocxDocPass() {
        assertNull(FicaFileRules.contentProblem("image/png", b64(0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 0)));
        assertNull(FicaFileRules.contentProblem("image/jpeg", b64(0xFF, 0xD8, 0xFF, 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1)));
        assertNull(FicaFileRules.contentProblem("application/vnd.openxmlformats-officedocument.wordprocessingml.document", b64('P', 'K', 3, 4, 0, 0, 0, 0, 0, 0, 0, 0)));
        assertNull(FicaFileRules.contentProblem("application/msword", b64(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1, 0, 0, 0, 0)));
    }
    @Test void unknownTypeAndGarbageFail() {
        assertNotNull(FicaFileRules.contentProblem("text/html", b64('<', 'h', 't', 'm', 'l', '>', 1, 2, 3, 4, 5, 6)));
        assertNotNull(FicaFileRules.contentProblem("application/pdf", "!!!"));
    }
    @Test void headerCannotBeBrokenOut() {
        String h = FicaFileRules.contentDisposition("a\"; x=1\r\nSet-Cookie: z.pdf");
        assertFalse(h.contains("\r"));
        assertFalse(h.contains("\n"));
        assertEquals(2, h.length() - h.replace("\"", "").length());
    }
    @Test void plainAndUnicodeNames() {
        assertEquals("attachment; filename=\"ID copy.pdf\"; filename*=UTF-8''ID%20copy.pdf", FicaFileRules.contentDisposition("ID copy.pdf"));
        assertTrue(FicaFileRules.contentDisposition("Café.pdf").contains("filename*=UTF-8''Caf%C3%A9.pdf"));
        assertTrue(FicaFileRules.contentDisposition(null).contains("document"));
    }
}
