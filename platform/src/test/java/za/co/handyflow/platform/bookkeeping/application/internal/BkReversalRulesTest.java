package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkReversalRules.*;

class BkReversalRulesTest {
    private static final LocalDate D = LocalDate.of(2026, 3, 10);
    private static Check ok() { return new Check("POSTED", false, false, 0, "Posted to the wrong client account", D, D.plusDays(5), true); }

    @Test void aCleanReversalIsAllowed() { assertNull(problem(ok())); }
    @Test void onlyPostedJournalsCanBeReversed() { assertTrue(problem(new Check("DRAFT", false, false, 0, "long enough reason", D, D, true)).contains("posted journal")); }
    @Test void aReversalCannotBeReversed() { assertTrue(problem(new Check("POSTED", true, false, 0, "long enough reason", D, D, true)).contains("itself a reversal")); }
    @Test void onlyOnce() { assertTrue(problem(new Check("POSTED", false, true, 0, "long enough reason", D, D, true)).contains("already been reversed")); }
    @Test void aMatchedBankLineMustBeUnmatchedFirst() { assertTrue(problem(new Check("POSTED", false, false, 1, "long enough reason", D, D, true)).contains("Unmatch the bank line")); }
    @Test void aReasonIsNeeded() {
        assertTrue(problem(new Check("POSTED", false, false, 0, "short", D, D, true)).contains("Say why"));
        assertTrue(problem(new Check("POSTED", false, false, 0, null, D, D, true)).contains("Say why"));
    }
    @Test void dateRules() {
        assertTrue(problem(new Check("POSTED", false, false, 0, "long enough reason", D, null, true)).contains("date of the reversal"));
        assertTrue(problem(new Check("POSTED", false, false, 0, "long enough reason", D, D.minusDays(1), true)).contains("before the journal"));
        assertTrue(problem(new Check("POSTED", false, false, 0, "long enough reason", D, D, false)).contains("closed"));
    }
    @Test void sameDayIsAllowed() { assertNull(problem(new Check("POSTED", false, false, 0, "long enough reason", D, D, true))); }
}
