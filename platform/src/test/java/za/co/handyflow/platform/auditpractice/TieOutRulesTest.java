package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.TieOutRules;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TieOutRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void tickMarkNeedsShortSymbolAndMeaning() {
        assertNull(TieOutRules.tickProblem("✓", "Agreed to bank statement"));
        assertNull(TieOutRules.tickProblem("F", "Footed"));
        assertNotNull(TieOutRules.tickProblem("", "x"));
        assertNotNull(TieOutRules.tickProblem("ABCDE", "x"));
        assertNotNull(TieOutRules.tickProblem("A B", "x"));
        assertNotNull(TieOutRules.tickProblem("F", " "));
    }

    @Test
    void bodyNeedsBothSourcesAndAmounts() {
        assertNull(TieOutRules.bodyProblem("Bank balance", "Ledger", d("100"), "Bank statement", d("100"), null));
        assertNotNull(TieOutRules.bodyProblem(" ", "A", d("1"), "B", d("1"), null));
        assertNotNull(TieOutRules.bodyProblem("x", "", d("1"), "B", d("1"), null));
        assertNotNull(TieOutRules.bodyProblem("x", "A", null, "B", d("1"), null));
        assertNotNull(TieOutRules.bodyProblem("x", "A", d("1"), "B", null, null));
    }

    @Test
    void stateIsAgreesExplainedOrUnexplained() {
        assertEquals("AGREES", TieOutRules.state(d("100.00"), d("100"), null));
        assertEquals("UNEXPLAINED", TieOutRules.state(d("100"), d("90"), null));
        assertEquals("UNEXPLAINED", TieOutRules.state(d("100"), d("90"), "  "));
        assertEquals("EXPLAINED", TieOutRules.state(d("100"), d("90"), "Cheque not yet presented"));
        assertEquals("AGREES", TieOutRules.state(d("5"), d("5.00"), "ignored"));
        assertEquals(0, d("10").compareTo(TieOutRules.difference(d("100"), d("90"))));
        TieOutRules.Summary s = TieOutRules.summarise(List.of("AGREES", "AGREES", "EXPLAINED", "UNEXPLAINED"));
        assertEquals(2, s.agree());
        assertEquals(1, s.explained());
        assertEquals(1, s.unexplained());
    }
}
