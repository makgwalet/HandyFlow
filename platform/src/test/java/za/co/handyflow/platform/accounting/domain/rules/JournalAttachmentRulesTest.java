package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JournalAttachmentRulesTest {

    @Test void aSmallPdfIsAccepted() {
        assertNull(JournalAttachmentRules.addProblem("invoice.pdf", "application/pdf", 1000, 0));
        assertNull(JournalAttachmentRules.addProblem("a.PNG", "IMAGE/PNG", 1000, 9));
    }

    @Test void emptyOversizeAndUnknownTypesAreRefused() {
        assertTrue(JournalAttachmentRules.addProblem("a.pdf", "application/pdf", 0, 0).contains("empty"));
        assertTrue(JournalAttachmentRules.addProblem("a.pdf", "application/pdf", JournalAttachmentRules.MAX_BYTES + 1, 0).contains("5 MB"));
        assertNull(JournalAttachmentRules.addProblem("a.pdf", "application/pdf", JournalAttachmentRules.MAX_BYTES, 0));
        assertTrue(JournalAttachmentRules.addProblem("a.exe", "application/x-msdownload", 10, 0).contains("Attach a PDF"));
        assertTrue(JournalAttachmentRules.addProblem("a.pdf", null, 10, 0).contains("Attach a PDF"));
    }

    @Test void namesAreChecked() {
        assertNotNull(JournalAttachmentRules.addProblem(null, "application/pdf", 10, 0));
        assertNotNull(JournalAttachmentRules.addProblem("  ", "application/pdf", 10, 0));
        assertNotNull(JournalAttachmentRules.addProblem("x".repeat(256), "application/pdf", 10, 0));
    }

    @Test void atMostTenPerJournal() {
        assertNull(JournalAttachmentRules.addProblem("a.pdf", "application/pdf", 10, 9));
        assertTrue(JournalAttachmentRules.addProblem("a.pdf", "application/pdf", 10, 10).contains("at most 10"));
    }

    @Test void onlyDraftAttachmentsCanBeRemoved() {
        assertNull(JournalAttachmentRules.removeProblem("DRAFT"));
        assertNotNull(JournalAttachmentRules.removeProblem("POSTED"));
        assertNotNull(JournalAttachmentRules.removeProblem("REVERSED"));
        assertNotNull(JournalAttachmentRules.removeProblem(null));
    }

    @Test void namesLoseSeparatorsQuotesAndLineBreaks() {
        assertEquals("a_b_c_d_e_f.pdf", JournalAttachmentRules.cleanName("a/b\\c\"d\re\nf.pdf"));
        assertNull(JournalAttachmentRules.cleanName(null));
    }
}
