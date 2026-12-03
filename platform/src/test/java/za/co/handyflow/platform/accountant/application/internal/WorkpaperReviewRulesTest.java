package za.co.handyflow.platform.accountant.application.internal;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.accountant.application.internal.WorkpaperReviewRules.*;

import org.junit.jupiter.api.Test;

import java.util.UUID;

/** Review controls on a workpaper file: who may review, sign off and reopen. */
class WorkpaperReviewRulesTest {
    UUID prep = UUID.randomUUID(), other = UUID.randomUUID();
    static final String GOOD = "Sole practitioner, no other staff";

    @Test void preparingNeedsADraft() {
        assertTrue(check(DRAFT, PREPARED, null, prep, true, false, true, true, null).allowed());
        assertEquals(INVALID_TRANSITION, check(PREPARED, PREPARED, null, prep, true, false, true, true, null).code());
    }

    @Test void reviewerMustBeSomeoneElse() {
        assertTrue(check(PREPARED, REVIEWED, prep, other, true, false, true, true, null).allowed());
        Decision d = check(PREPARED, REVIEWED, prep, prep, true, false, true, true, null);
        assertEquals(SEGREGATION_OF_DUTIES, d.code());
        assertTrue(d.message().contains("prepared"));
    }

    @Test void onePersonPracticeMayReviewOwnWorkWithAReasonThatIsRecorded() {
        Decision no = check(PREPARED, REVIEWED, prep, prep, true, false, false, false, null);
        assertEquals(REASON_REQUIRED, no.code());
        assertEquals(REASON_REQUIRED, check(PREPARED, REVIEWED, prep, prep, true, false, false, false, "short").code());
        Decision ok = check(PREPARED, REVIEWED, prep, prep, true, false, false, false, GOOD);
        assertTrue(ok.allowed());
        assertTrue(ok.exception());
    }

    @Test void filesWithNoKnownPreparerAreNotBlocked() {
        Decision d = check(PREPARED, REVIEWED, null, prep, true, false, true, true, null);
        assertTrue(d.allowed());
        assertFalse(d.exception());
    }

    @Test void signOffNeedsThePermissionAReviewedFileAndSomeoneOtherThanThePreparer() {
        assertEquals(SIGNOFF_PERMISSION_REQUIRED, check(REVIEWED, SIGNED_OFF, prep, other, true, false, true, true, null).code());
        assertEquals(INVALID_TRANSITION, check(PREPARED, SIGNED_OFF, prep, other, true, true, true, true, null).code());
        assertTrue(check(REVIEWED, SIGNED_OFF, prep, other, true, true, true, true, null).allowed());
        assertEquals(SEGREGATION_OF_DUTIES, check(REVIEWED, SIGNED_OFF, prep, prep, true, true, true, true, null).code());
    }

    @Test void soleSignerMayCloseTheirOwnFileWithAReason() {
        assertEquals(REASON_REQUIRED, check(REVIEWED, SIGNED_OFF, prep, prep, true, true, true, false, null).code());
        Decision ok = check(REVIEWED, SIGNED_OFF, prep, prep, true, true, true, false, GOOD);
        assertTrue(ok.allowed());
        assertTrue(ok.exception());
    }

    @Test void reopeningDependsOnWhereTheFileIs() {
        assertEquals(INVALID_TRANSITION, check(DRAFT, DRAFT, prep, prep, true, true, true, true, GOOD).code());
        assertTrue(check(PREPARED, DRAFT, prep, prep, true, false, true, true, null).allowed());
        assertEquals(REASON_REQUIRED, check(REVIEWED, DRAFT, prep, other, true, false, true, true, null).code());
        assertTrue(check(REVIEWED, DRAFT, prep, other, true, false, true, true, GOOD).allowed());
    }

    @Test void reopeningASignedOffFileNeedsThePermissionAndAReason() {
        assertEquals(SIGNOFF_PERMISSION_REQUIRED, check(SIGNED_OFF, DRAFT, prep, other, true, false, true, true, GOOD).code());
        assertEquals(REASON_REQUIRED, check(SIGNED_OFF, DRAFT, prep, other, true, true, true, true, "  ").code());
        assertTrue(check(SIGNED_OFF, DRAFT, prep, other, true, true, true, true, GOOD).allowed());
    }

    @Test void reasonLength() {
        assertNotNull(reasonProblem(null));
        assertNotNull(reasonProblem("123456789"));
        assertNull(reasonProblem("1234567890"));
        assertNull(reasonProblem("x".repeat(300)));
        assertNotNull(reasonProblem("x".repeat(301)));
    }

    @Test void markingReviewedNeedsTheReviewPermission() {
        Decision d = check(PREPARED, REVIEWED, prep, other, false, false, true, true, null);
        assertEquals(REVIEW_PERMISSION_REQUIRED, d.code());
        assertTrue(check(PREPARED, REVIEWED, prep, other, true, false, true, true, null).allowed());
    }

    @Test void unknownStatusIsRefused() {
        assertEquals(INVALID_TRANSITION, check(DRAFT, "APPROVED", prep, prep, true, true, true, true, GOOD).code());
        assertEquals(INVALID_TRANSITION, check(DRAFT, null, prep, prep, true, true, true, true, GOOD).code());
    }

    @Test void onlySignedOffFilesAreLocked() {
        assertTrue(locked(SIGNED_OFF));
        assertFalse(locked(REVIEWED));
        assertFalse(locked(DRAFT));
    }

    @Test void auditNoteSaysWhatHappened() {
        assertEquals("REVIEWED -> SIGNED_OFF", note("REVIEWED", "SIGNED_OFF", null, false));
        assertEquals("SIGNED_OFF -> DRAFT: Client sent a late invoice", note("SIGNED_OFF", "DRAFT", " Client sent a late invoice ", false));
        assertTrue(note("PREPARED", "REVIEWED", GOOD, true).contains("same person"));
        assertTrue(note("A", "B", "x".repeat(900), false).length() <= 500);
    }
}
