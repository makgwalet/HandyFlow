package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class BkReconRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void statementDifferenceIsZeroWhenLinesExplainTheStatement() {
        assertEquals(0, BkReconRules.statementDifference(d("1000"), d("1650"), d("900"), d("250")).signum());
    }
    @Test void missingLinesShowAsADifference() {
        assertEquals(0, d("250").compareTo(BkReconRules.statementDifference(d("1000"), d("1650"), d("900"), d("0"))));
    }
    @Test void bookDifferenceIsNullWhenUnlinked() {
        assertNull(BkReconRules.bookDifference(null, d("5")));
        assertEquals(0, d("-50").compareTo(BkReconRules.bookDifference(d("100"), d("150"))));
    }
    @Test void cleanNeedsNoNote() {
        assertNull(BkReconRules.signProblem(BigDecimal.ZERO, BigDecimal.ZERO, 0, null));
        assertNull(BkReconRules.signProblem(BigDecimal.ZERO, null, 0, null));
    }
    @Test void anythingOpenNeedsAReason() {
        assertNotNull(BkReconRules.signProblem(d("1"), BigDecimal.ZERO, 0, null));
        assertNotNull(BkReconRules.signProblem(BigDecimal.ZERO, d("5"), 0, "short"));
        assertNotNull(BkReconRules.signProblem(BigDecimal.ZERO, BigDecimal.ZERO, 2, "   "));
        assertNull(BkReconRules.signProblem(BigDecimal.ZERO, BigDecimal.ZERO, 2, "Two slips outstanding at client"));
    }
    @Test void monthIsChecked() {
        assertNull(BkReconRules.problemWithMonth(2026, 9));
        assertNotNull(BkReconRules.problemWithMonth(2026, 13));
        assertNotNull(BkReconRules.problemWithMonth(1999, 1));
    }
}
