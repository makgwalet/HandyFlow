package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.SampleRules;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class SampleRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void aSampleNeedsAPopulationAndTheReasonForTheSelection() {
        assertNull(SampleRules.sampleProblem("Large debtors", "All debtors at year end", 120, d("5000000"), "Balances over 100 000"));
        assertNotNull(SampleRules.sampleProblem(" ", "x", null, null, "y"));
        assertNotNull(SampleRules.sampleProblem("T", "", null, null, "y"));
        assertNotNull(SampleRules.sampleProblem("T", "x", null, null, " "));
        assertNotNull(SampleRules.sampleProblem("T", "x", -1, null, "y"));
        assertNotNull(SampleRules.sampleProblem("T", "x", null, d("-1"), "y"));
    }

    @Test
    void readsPastedItems_withOptionalDescriptionAndAmount() {
        SampleRules.Parsed p = SampleRules.parse("INV-001, Acme Ltd, 12 500.50\nINV-002\n\nINV-003,Beta, \nINV-004\tGamma, with comma\t900\n,no ref,10\nINV-005,Delta,abc\n");
        assertEquals(4, p.lines().size());
        assertEquals(0, d("12500.50").compareTo(p.lines().get(0).amount()));
        assertNull(p.lines().get(1).description());
        assertNull(p.lines().get(2).amount());
        assertEquals("Gamma, with comma", p.lines().get(3).description());
        assertEquals(2, p.problems().size());
        assertTrue(p.problems().get(0).startsWith("Line 6"));
        assertTrue(p.problems().get(1).startsWith("Line 7"));
        assertEquals(1, SampleRules.parse(" ").problems().size());
    }

    @Test
    void anExceptionNeedsItsNote() {
        assertNull(SampleRules.resultProblem("NO_EXCEPTION", null));
        assertNull(SampleRules.resultProblem("EXCEPTION", "Invoice dated after year end"));
        assertNotNull(SampleRules.resultProblem("EXCEPTION", " "));
        assertNotNull(SampleRules.resultProblem("MAYBE", null));
        assertNull(SampleRules.resultProblem("PENDING", null));
    }

    @Test
    void completingNeedsItemsAllTestedAndTheConclusion() {
        assertNull(SampleRules.completeProblem("OPEN", 5, 0, "No further work needed"));
        assertNotNull(SampleRules.completeProblem("OPEN", 0, 0, "x"));
        assertNotNull(SampleRules.completeProblem("OPEN", 5, 2, "x"));
        assertNotNull(SampleRules.completeProblem("OPEN", 5, 0, " "));
        assertNotNull(SampleRules.completeProblem("COMPLETED", 5, 0, "x"));
        assertNotNull(SampleRules.openProblem("COMPLETED"));
    }

    @Test
    void coverageAndExceptionRateAreSimpleShares() {
        assertEquals(0, d("40.0").compareTo(SampleRules.coveragePercent(d("2000000"), d("5000000"))));
        assertNull(SampleRules.coveragePercent(null, d("5")));
        assertNull(SampleRules.coveragePercent(d("5"), d("0")));
        assertEquals(0, d("12.5").compareTo(SampleRules.exceptionRate(1, 8)));
        assertNull(SampleRules.exceptionRate(0, 0));
    }
}
