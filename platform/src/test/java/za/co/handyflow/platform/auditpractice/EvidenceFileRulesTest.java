package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.EvidenceFileRules;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class EvidenceFileRulesTest {
    private static final byte[] PDF = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);

    @Test void hashIsTheKnownSha256() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", EvidenceFileRules.sha256("abc".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(64, EvidenceFileRules.sha256(new byte[0]).length());
    }
    @Test void integrityNoticesAChangedFile() {
        byte[] a = "abc".getBytes(StandardCharsets.US_ASCII);
        String h = EvidenceFileRules.sha256(a);
        assertTrue(EvidenceFileRules.intact(a, h));
        assertTrue(EvidenceFileRules.intact(a, h.toUpperCase()));
        assertFalse(EvidenceFileRules.intact("abd".getBytes(StandardCharsets.US_ASCII), h));
        assertFalse(EvidenceFileRules.intact(a, null));
    }
    @Test void acceptsADocumentAndRefusesThePlainlyWrong() {
        assertNull(EvidenceFileRules.fileProblem("bank.pdf", 100, PDF));
        assertNotNull(EvidenceFileRules.fileProblem("bank.pdf", 0, PDF));
        assertNotNull(EvidenceFileRules.fileProblem("bank.pdf", EvidenceFileRules.MAX_BYTES + 1, PDF));
        assertNotNull(EvidenceFileRules.fileProblem(" ", 100, PDF));
        assertNotNull(EvidenceFileRules.fileProblem("bank.png", 100, PDF));
        assertNotNull(EvidenceFileRules.fileProblem("notes.txt", 100, "hello".getBytes(StandardCharsets.US_ASCII)));
        assertNotNull(EvidenceFileRules.fileProblem("tool.pdf", 100, new byte[]{'M', 'Z', 1, 2}));
    }
    @Test void namesLoseFoldersAndControlCharacters() {
        assertEquals("a.pdf", EvidenceFileRules.safeFileName("C:\\x\\y\\a.pdf"));
        assertEquals("b.pdf", EvidenceFileRules.safeFileName("../../b.pdf"));
        assertNull(EvidenceFileRules.safeFileName("   "));
        assertNull(EvidenceFileRules.safeFileName(null));
        assertEquals("a_b.pdf", EvidenceFileRules.safeFileName("a\"b.pdf"));
    }
}
