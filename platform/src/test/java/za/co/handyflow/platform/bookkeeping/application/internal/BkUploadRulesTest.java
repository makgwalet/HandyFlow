package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BkUploadRulesTest {
    private static final byte[] PDF = "%PDF-1.7 rest of a pdf".getBytes();
    private static final byte[] EXE = {0x4D, 0x5A, 0, 0, 0, 0};

    @Test void acceptsAGoodPdfOnAnOpenRequest() {
        assertNull(BkUploadRules.problem("OPEN", 0, "statement.pdf", 1000, PDF));
        assertNull(BkUploadRules.problem("OPEN", 4, "statement.pdf", BkUploadRules.MAX_BYTES, PDF));
    }
    @Test void refusesWhenTheRequestIsNotOpen() {
        assertNotNull(BkUploadRules.problem("ANSWERED", 0, "a.pdf", 10, PDF));
        assertNotNull(BkUploadRules.problem("CLOSED", 0, "a.pdf", 10, PDF));
    }
    @Test void refusesTooManyEmptyOrLargeFiles() {
        assertNotNull(BkUploadRules.problem("OPEN", BkUploadRules.MAX_FILES, "a.pdf", 10, PDF));
        assertNotNull(BkUploadRules.problem("OPEN", 0, "a.pdf", 0, PDF));
        assertNotNull(BkUploadRules.problem("OPEN", 0, "a.pdf", BkUploadRules.MAX_BYTES + 1, PDF));
    }
    @Test void refusesProgramsAndMismatchedNames() {
        assertTrue(BkUploadRules.problem("OPEN", 0, "invoice.pdf", 10, EXE).contains("program"));
        assertNotNull(BkUploadRules.problem("OPEN", 0, "photo.png", 10, PDF));
        assertNotNull(BkUploadRules.problem("OPEN", 0, "notes.txt", 10, PDF));
    }
    @Test void safeNameDropsFoldersAndControlCharacters() {
        assertEquals("statement.pdf", BkUploadRules.safeName("C:\\Users\\jo\\statement.pdf"));
        assertEquals("a.pdf", BkUploadRules.safeName("../../etc/a.pdf"));
        assertEquals("ab.pdf", BkUploadRules.safeName("a\u0000b\n.pdf"));
        assertEquals("file", BkUploadRules.safeName("  "));
        assertEquals("file", BkUploadRules.safeName(null));
    }
    @Test void safeNameShortensButKeepsTheExtension() {
        String n = BkUploadRules.safeName("x".repeat(300) + ".pdf");
        assertEquals(BkUploadRules.MAX_NAME, n.length());
        assertTrue(n.endsWith(".pdf"));
    }
    @Test void aSentFileCanOnlyBeTakenBackWhileTheRequestIsOpen() {
        assertNull(BkUploadRules.removeProblem("OPEN"));
        assertNotNull(BkUploadRules.removeProblem("ANSWERED"));
        assertNotNull(BkUploadRules.removeProblem("CLOSED"));
        assertNotNull(BkUploadRules.removeProblem(null));
    }
}
