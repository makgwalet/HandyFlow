package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class BankMatchUndoRulesTest {

    private static final LocalDate D = LocalDate.of(2026, 10, 15);

    @Test void aLineMatchedToAnExistingJournalLineCanStillBeUnmatchedAsBefore() {
        assertNull(BankMatchRules.unmatchProblem(true, "MATCHED", D, null));
        assertNull(BankMatchRules.unmatchProblem(true, "MATCHED", false, D, null));
    }

    @Test void aBookedLineStaysWhileItsJournalIsPosted() {
        assertNotNull(BankMatchRules.unmatchProblem(true, "NEW_JOURNAL", D, null));
        assertNotNull(BankMatchRules.unmatchProblem(true, "RULE", false, D, null));
    }

    @Test void aBookedLineCanBeUnmatchedOnceItsJournalIsReversed() {
        assertNull(BankMatchRules.unmatchProblem(true, "NEW_JOURNAL", true, D, null));
        assertNull(BankMatchRules.unmatchProblem(true, "RULE", true, D, null));
    }

    @Test void signedOffAndNotMatchedAreStillRefused() {
        assertNotNull(BankMatchRules.unmatchProblem(false, "NEW_JOURNAL", true, D, null));
        assertNotNull(BankMatchRules.unmatchProblem(true, "NEW_JOURNAL", true, D, D));
        assertNull(BankMatchRules.unmatchProblem(true, "NEW_JOURNAL", true, D, D.minusDays(1)));
    }

    @Test void undoingAPostedBookingDraftsTheReversalFirst() {
        var u = BankMatchRules.undoBooking(true, "NEW_JOURNAL", "POSTED", D, null);
        assertNull(u.problem());
        assertEquals(BankMatchRules.UndoStep.DRAFT_REVERSAL, u.step());
        assertEquals(BankMatchRules.UndoStep.DRAFT_REVERSAL, BankMatchRules.undoBooking(true, "RULE", "POSTED", D, null).step());
    }

    @Test void undoingAReversedBookingFreesTheLine() {
        var u = BankMatchRules.undoBooking(true, "NEW_JOURNAL", "REVERSED", D, null);
        assertNull(u.problem());
        assertEquals(BankMatchRules.UndoStep.UNMATCH, u.step());
    }

    @Test void undoRefusesWhatItCannotDo() {
        assertNotNull(BankMatchRules.undoBooking(false, null, null, D, null).problem());
        assertTrue(BankMatchRules.undoBooking(true, "MATCHED", "POSTED", D, null).problem().contains("Un-match"));
        assertNotNull(BankMatchRules.undoBooking(true, "NEW_JOURNAL", null, D, null).problem());
        assertNotNull(BankMatchRules.undoBooking(true, "NEW_JOURNAL", "POSTED", D, D).problem());
        assertNull(BankMatchRules.undoBooking(true, "NEW_JOURNAL", "POSTED", D, D.minusDays(1)).problem());
        assertNull(BankMatchRules.undoBooking(true, "NEW_JOURNAL", "POSTED", D, D.minusDays(1)).problem());
    }
}
