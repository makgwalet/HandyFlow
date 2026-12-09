package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BkPeriodUnreviewedTest {
    @Test void unreviewedReconciliationsAreNamedInTheBlockers() {
        assertEquals("1 reconciliation is not yet reviewed", BkPeriodRules.blockers(0, 0, 0, 0, 1));
        assertEquals("2 reconciliations are not yet reviewed", BkPeriodRules.blockers(0, 0, 0, 0, 2));
        assertEquals("1 bank line is not reconciled and 1 reconciliation is not yet reviewed", BkPeriodRules.blockers(1, 0, 0, 0, 1));
    }
    @Test void anUnreviewedReconciliationNeedsAnAcknowledgementAndANote() {
        String p = BkPeriodRules.closeProblem(0, 0, 0, 0, 1, false, null);
        assertTrue(p.startsWith("1 reconciliation is not yet reviewed"));
        assertNotNull(BkPeriodRules.closeProblem(0, 0, 0, 0, 1, true, "abc"));
        assertNull(BkPeriodRules.closeProblem(0, 0, 0, 0, 1, true, "Reviewer is on leave"));
    }
    @Test void withNothingUnreviewedNothingChanges() {
        assertNull(BkPeriodRules.closeProblem(0, 0, 0, 0, 0, false, null));
        assertEquals(BkPeriodRules.blockers(3, 1, 1, 2), BkPeriodRules.blockers(3, 1, 1, 2, 0));
        assertEquals(BkPeriodRules.closeProblem(1, 0, 0, 0, false, null), BkPeriodRules.closeProblem(1, 0, 0, 0, 0, false, null));
    }
}
