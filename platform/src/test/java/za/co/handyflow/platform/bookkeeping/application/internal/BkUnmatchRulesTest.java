package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkUnmatchRules.*;

class BkUnmatchRulesTest {
    @Test void aMatchedLineInAnOpenMonthWithAReasonMayBeUnmatched() { assertNull(problem(true, true, "Matched to the wrong payment")); }
    @Test void aLineThatIsNotMatchedHasNothingToRemove() { assertTrue(problem(false, true, "a good enough reason").contains("not matched")); }
    @Test void aClosedMonthIsLeftAlone() { assertTrue(problem(true, false, "a good enough reason").contains("closed")); }
    @Test void aReasonIsNeeded() {
        assertTrue(problem(true, true, "short").contains("Say why"));
        assertTrue(problem(true, true, null).contains("Say why"));
        assertTrue(problem(true, true, "   too short  ").contains("Say why"));
    }
    @Test void adviceOnlyWhenASignedReconciliationIsAffected() {
        assertTrue(advice(true).contains("sign it off again"));
        assertEquals("", advice(false));
    }
}
