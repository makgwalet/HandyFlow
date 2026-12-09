package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkBankLineDeleteRules.problem;

class BkBankLineDeleteRulesTest {
    private static final String WHY = "Imported twice by mistake";

    @Test void aCleanLineCanGo() { assertNull(problem(false, true, 0, WHY)); }
    @Test void aMatchedLineMustBeUnmatchedFirst() { assertTrue(problem(true, true, 0, WHY).contains("Remove the match first")); }
    @Test void aClosedMonthIsRefused() { assertTrue(problem(false, false, 0, WHY).contains("closed")); }
    @Test void anOpenQueryBlocksIt() { assertTrue(problem(false, true, 1, WHY).contains("open client query")); }
    @Test void aReasonIsNeeded() {
        assertTrue(problem(false, true, 0, "short").contains("Say why"));
        assertTrue(problem(false, true, 0, null).contains("Say why"));
        assertTrue(problem(false, true, 0, "          ").contains("Say why"));
    }
    @Test void matchedIsReportedBeforeOtherProblems() { assertTrue(problem(true, false, 3, null).contains("matched")); }
}
