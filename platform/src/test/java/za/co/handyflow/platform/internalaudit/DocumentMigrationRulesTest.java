package za.co.handyflow.platform.internalaudit.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentMigrationRules.Facts;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentMigrationRules.Verdict;

import java.util.List;
import java.util.Map;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentMigrationRules.Candidate;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentMigrationRules.Stored;

import static org.junit.jupiter.api.Assertions.*;

class DocumentMigrationRulesTest {
    private static final String PDF = "application/pdf";
    private static Facts ok() { return new Facts(true, true, 1000, PDF, "abc", "abc"); }

    @Test void aGoodFileStartsPending() {
        Verdict v = DocumentMigrationRules.classify(ok(), "a.pdf");
        assertEquals("PENDING", v.status()); assertNull(v.reason());
    }

    @Test void aFileWithNoRecordedChecksumStartsPendingWithANote() {
        Verdict v = DocumentMigrationRules.classify(new Facts(true, true, 1000, PDF, null, "abc"), "a.pdf");
        assertEquals("PENDING", v.status()); assertNotNull(v.reason());
        assertEquals("PENDING", DocumentMigrationRules.classify(new Facts(true, true, 1000, PDF, " ", "abc"), "a.pdf").status());
    }

    @Test void everyProblemIsHeldForReviewWithAReason() {
        for (Facts f : new Facts[]{
                new Facts(false, false, 0, null, null, null),            // nothing stored
                new Facts(true, false, 0, null, null, null),             // cannot be decoded
                new Facts(true, true, 0, PDF, null, "x"),                // empty
                new Facts(true, true, DocumentMigrationRules.MAX_BYTES + 1, PDF, null, "x"), // too big
                new Facts(true, true, 100, null, null, "x"),             // type not accepted
                new Facts(true, true, 100, PDF, "aaa", "bbb")}) {        // checksum differs
            Verdict v = DocumentMigrationRules.classify(f, "a.pdf");
            assertEquals("MANUAL_REVIEW_REQUIRED", v.status());
            assertNotNull(v.reason());
        }
    }

    @Test void theSizeLimitIsInclusive() {
        assertEquals("PENDING", DocumentMigrationRules.classify(new Facts(true, true, DocumentMigrationRules.MAX_BYTES, PDF, null, "x"), "a.pdf").status());
    }

    @Test void checksumsCompareIgnoringCase() {
        assertEquals("PENDING", DocumentMigrationRules.classify(new Facts(true, true, 10, PDF, "ABC", "abc"), "a.pdf").status());
    }

    @Test void sniffingGoesByTheBytes() {
        byte[] pdf = "%PDF-1.7 rest of file".getBytes();
        assertEquals(PDF, DocumentMigrationRules.sniff(pdf, "x.bin"));
        byte[] zip = {'P', 'K', 3, 4, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        assertTrue(DocumentMigrationRules.sniff(zip, "a.docx").contains("wordprocessingml"));
        assertTrue(DocumentMigrationRules.sniff(zip, "a.XLSX").contains("spreadsheetml"));
        assertNull(DocumentMigrationRules.sniff(zip, "a.zip"));
        assertNull(DocumentMigrationRules.sniff("plain text file here".getBytes(), "a.txt"));
        assertNull(DocumentMigrationRules.sniff(new byte[3], "a.pdf"));
        assertNull(DocumentMigrationRules.sniff(null, "a.pdf"));
    }

    @Test void statusMoves() {
        assertTrue(DocumentMigrationRules.moveAllowed("PENDING", "COPYING"));
        assertTrue(DocumentMigrationRules.moveAllowed("COPYING", "COPIED"));
        assertTrue(DocumentMigrationRules.moveAllowed("COPIED", "VERIFIED"));
        assertTrue(DocumentMigrationRules.moveAllowed("VERIFIED", "CUTOVER"));
        assertTrue(DocumentMigrationRules.moveAllowed("CUTOVER", "VERIFIED"));          // rollback
        assertTrue(DocumentMigrationRules.moveAllowed("FAILED", "PENDING"));
        assertTrue(DocumentMigrationRules.moveAllowed("MANUAL_REVIEW_REQUIRED", "EXCLUDED"));
        assertFalse(DocumentMigrationRules.moveAllowed("PENDING", "CUTOVER"));          // nothing skips copying and checking
        assertFalse(DocumentMigrationRules.moveAllowed("COPIED", "CUTOVER"));           // cutover needs a verified copy
        assertFalse(DocumentMigrationRules.moveAllowed("CUTOVER", "PENDING"));
        assertFalse(DocumentMigrationRules.moveAllowed("CUTOVER", "EXCLUDED"));         // a live file cannot be quietly dropped
        assertFalse(DocumentMigrationRules.moveAllowed("EXCLUDED", "VERIFIED"));
        assertFalse(DocumentMigrationRules.moveAllowed(null, "PENDING"));
        assertFalse(DocumentMigrationRules.moveAllowed("NOPE", "PENDING"));
    }

    @Test void everyStatusHasAnEntryOrIsTerminalByChoice() {
        for (String s : DocumentMigrationRules.STATUSES) assertDoesNotThrow(() -> DocumentMigrationRules.moveAllowed(s, "PENDING"));
    }

    @Test void percentDoneCountsVerifiedAndCutOverAndIgnoresExcluded() {
        assertEquals(0, DocumentMigrationRules.percentDone(Map.of()));
        assertEquals(50, DocumentMigrationRules.percentDone(Map.of("PENDING", 5, "VERIFIED", 3, "CUTOVER", 2)));
        assertEquals(100, DocumentMigrationRules.percentDone(Map.of("VERIFIED", 4, "EXCLUDED", 6)));
        assertEquals(0, DocumentMigrationRules.percentDone(Map.of("EXCLUDED", 6)));
        assertEquals(33, DocumentMigrationRules.percentDone(Map.of("PENDING", 2, "VERIFIED", 1)));
    }

    private static List<Candidate> c(String... statuses) { return java.util.Arrays.stream(statuses).map(Candidate::new).toList(); }

    @Test void versionsAreCopiedInOrder() {
        assertEquals(0, DocumentMigrationRules.nextToCopy(c("PENDING", "PENDING", "PENDING")));
        assertEquals(1, DocumentMigrationRules.nextToCopy(c("COPIED", "PENDING", "PENDING")));
        assertEquals(2, DocumentMigrationRules.nextToCopy(c("VERIFIED", "CUTOVER", "PENDING")));
        assertEquals(1, DocumentMigrationRules.nextToCopy(c("EXCLUDED", "PENDING")));      // left out on purpose, so passed over
        assertEquals(-1, DocumentMigrationRules.nextToCopy(c("COPIED", "COPIED")));         // nothing pending
        assertEquals(-1, DocumentMigrationRules.nextToCopy(c()));
    }

    @Test void anythingInTheWayBlocksTheLaterVersions() {
        for (String blocker : List.of("FAILED", "MANUAL_REVIEW_REQUIRED", "COPYING", "VERIFICATION_FAILED"))
            assertEquals(-1, DocumentMigrationRules.nextToCopy(c("COPIED", blocker, "PENDING")), blocker);
    }

    @Test void aFailedCheckIsCheckedAgainNotCopiedAgain() {
        assertTrue(DocumentMigrationRules.moveAllowed("VERIFICATION_FAILED", "COPIED"));
        assertFalse(DocumentMigrationRules.moveAllowed("VERIFICATION_FAILED", "PENDING"));
    }

    @Test void verificationNeedsEveryComparisonToHold() {
        Stored good = new Stored(100, PDF, "abc");
        assertEquals("VERIFIED", DocumentMigrationRules.verify("abc", 100, PDF, "abc", good).status());
        assertEquals("VERIFIED", DocumentMigrationRules.verify(null, 100, PDF, "abc", good).status());            // no recorded reference: the current source is the reference
        assertEquals("VERIFIED", DocumentMigrationRules.verify("ABC", 100, PDF, "abc", new Stored(100, PDF, "ABC")).status());
        assertEquals("VERIFICATION_FAILED", DocumentMigrationRules.verify("abc", 100, PDF, "abc", null).status());
        assertEquals("VERIFICATION_FAILED", DocumentMigrationRules.verify("abc", 100, PDF, "abc", new Stored(100, PDF, "zzz")).status());
        assertEquals("VERIFICATION_FAILED", DocumentMigrationRules.verify("abc", 100, PDF, "abc", new Stored(99, PDF, "abc")).status());
        assertEquals("VERIFICATION_FAILED", DocumentMigrationRules.verify("abc", 100, PDF, "abc", new Stored(100, "image/png", "abc")).status());
        assertEquals("VERIFICATION_FAILED", DocumentMigrationRules.verify("abc", 100, null, "abc", good).status());
        assertEquals("VERIFICATION_FAILED", DocumentMigrationRules.verify("abc", 100, PDF, "abc", new Stored(100, PDF, null)).status());
    }

    @Test void aSourceThatChangedSinceDiscoveryNeverVerifies() {
        Verdict v = DocumentMigrationRules.verify("abc", 100, PDF, "changed", new Stored(100, PDF, "changed"));
        assertEquals("VERIFICATION_FAILED", v.status());
        assertTrue(v.reason().contains("changed"));
    }

    @Test
    void readFromServesDatabaseUntilCutOver() {
        assertEquals("DATABASE", DocumentMigrationRules.readFrom(false, "abc", "abc"));
    }

    @Test
    void readFromServesDocumentsOnlyWhenChecksumMatches() {
        assertEquals("DOCUMENTS", DocumentMigrationRules.readFrom(true, "ABC", "abc"));
    }

    @Test
    void readFromFallsBackWhenDocumentsFailsOrDiffers() {
        assertEquals("DATABASE_FALLBACK", DocumentMigrationRules.readFrom(true, null, "abc"));
        assertEquals("DATABASE_FALLBACK", DocumentMigrationRules.readFrom(true, "xyz", "abc"));
        assertEquals("DATABASE_FALLBACK", DocumentMigrationRules.readFrom(true, "abc", null));
    }
}
