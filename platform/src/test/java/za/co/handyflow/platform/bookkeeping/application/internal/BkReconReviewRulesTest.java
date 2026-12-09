package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BkReconReviewRulesTest {
    @Test void someoneElseReviewsWithNoReason() {
        assertNull(BkReconReviewRules.problem(false, false, true, false, null));
        assertNull(BkReconReviewRules.problem(false, false, false, false, null));
    }
    @Test void signingAndReviewingYourOwnNeedsAReasonOnlyWhenSeparationIsOn() {
        assertNotNull(BkReconReviewRules.problem(false, false, true, true, null));
        assertNotNull(BkReconReviewRules.problem(false, false, true, true, "too short"));
        assertNull(BkReconReviewRules.problem(false, false, true, true, "Sole bookkeeper, no one else"));
        assertNull(BkReconReviewRules.problem(false, false, false, true, null));
    }
    @Test void aReplacedOrAlreadyReviewedRecordCannotBeReviewed() {
        assertTrue(BkReconReviewRules.problem(true, false, false, false, null).contains("replaced"));
        assertTrue(BkReconReviewRules.problem(false, true, false, false, null).contains("already been reviewed"));
        assertNotNull(BkReconReviewRules.problem(true, true, true, true, "A good enough reason"));
    }
    @Test void aReasonOfOnlySpacesDoesNotCount() {
        assertNotNull(BkReconReviewRules.problem(false, false, true, true, "            "));
    }
}
