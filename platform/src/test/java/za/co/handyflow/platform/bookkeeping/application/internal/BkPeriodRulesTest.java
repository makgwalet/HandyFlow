package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BkPeriodRulesTest {
    @Test void cleanMonthClosesWithoutNote() { assertNull(BkPeriodRules.closeProblem(0, 0, false, null)); }
    @Test void openItemsBlockUntilAcknowledged() {
        String p = BkPeriodRules.closeProblem(3, 1, false, null);
        assertTrue(p.startsWith("3 bank lines are not reconciled and 1 journal is still a draft"));
    }
    @Test void acknowledgedNeedsANote() {
        assertNotNull(BkPeriodRules.closeProblem(1, 0, true, "  "));
        assertNotNull(BkPeriodRules.closeProblem(1, 0, true, "abc"));
        assertNull(BkPeriodRules.closeProblem(1, 0, true, "Client never sent the slip"));
    }
    @Test void singularWording() { assertEquals("1 bank line is not reconciled", BkPeriodRules.blockers(1, 0)); }
    @Test void unsignedBanksAndOpenQueriesAlsoNeedAReason() {
        assertEquals("1 bank account has no signed reconciliation and 2 client queries are unanswered", BkPeriodRules.blockers(0, 0, 1, 2));
        assertNotNull(BkPeriodRules.closeProblem(0, 0, 1, 0, false, null));
        assertNotNull(BkPeriodRules.closeProblem(0, 0, 0, 1, true, "no"));
        assertNull(BkPeriodRules.closeProblem(0, 0, 2, 3, true, "Client has no statements yet"));
        assertNull(BkPeriodRules.closeProblem(0, 0, 0, 0, false, null));
    }
    @Test void reopenNeedsARealReason() {
        assertNotNull(BkPeriodRules.reopenProblem(null));
        assertNotNull(BkPeriodRules.reopenProblem("oops"));
        assertNull(BkPeriodRules.reopenProblem("Late invoice from supplier found"));
    }
}
