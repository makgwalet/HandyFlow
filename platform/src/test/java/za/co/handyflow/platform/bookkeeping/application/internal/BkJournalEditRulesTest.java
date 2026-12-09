package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BkJournalEditRulesTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }
    private static BkJournalEditRules.Line dr(String s) { return new BkJournalEditRules.Line(b(s), null); }
    private static BkJournalEditRules.Line cr(String s) { return new BkJournalEditRules.Line(null, b(s)); }

    @Test void onlyAnUnlinkedDraftCanBeEdited() {
        assertNull(BkJournalEditRules.statusProblem("DRAFT", 0));
        assertNotNull(BkJournalEditRules.statusProblem("POSTED", 0));
        assertTrue(BkJournalEditRules.statusProblem("DRAFT", 1).contains("matched"));
    }
    @Test void aBalancedPairOfLinesIsAccepted() {
        assertNull(BkJournalEditRules.linesProblem(List.of(dr("100.00"), cr("100"))));
        assertNull(BkJournalEditRules.linesProblem(List.of(dr("60"), dr("40.50"), cr("100.50"))));
    }
    @Test void needsTwoLines() {
        assertNotNull(BkJournalEditRules.linesProblem(List.of(dr("0"))));
        assertNotNull(BkJournalEditRules.linesProblem(List.of()));
        assertNotNull(BkJournalEditRules.linesProblem(null));
    }
    @Test void refusesUnbalancedAndSaysBothTotals() {
        String p = BkJournalEditRules.linesProblem(List.of(dr("100"), cr("99.99")));
        assertTrue(p.contains("100") && p.contains("99.99"));
    }
    @Test void refusesBadLines() {
        assertNotNull(BkJournalEditRules.linesProblem(List.of(new BkJournalEditRules.Line(b("5"), b("5")), cr("0"))));
        assertNotNull(BkJournalEditRules.linesProblem(List.of(dr("100"), new BkJournalEditRules.Line(null, null), cr("100"))));
        assertNotNull(BkJournalEditRules.linesProblem(List.of(dr("-100"), cr("-100"))));
        assertNotNull(BkJournalEditRules.linesProblem(List.of(dr("10.005"), cr("10.005"))));
    }
    @Test void trailingZerosAreNotExtraDecimals() {
        assertNull(BkJournalEditRules.linesProblem(List.of(dr("10.500"), cr("10.50"))));
    }
}
