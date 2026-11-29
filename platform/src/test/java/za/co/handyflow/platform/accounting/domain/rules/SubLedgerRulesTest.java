package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class SubLedgerRulesTest {

    private static BigDecimal n(String s) { return new BigDecimal(s); }

    @Test void equalToTheCentMatchesWhateverTheScale() {
        var r = SubLedgerRules.compare(n("100.0"), n("100.00"), 0, 0);
        assertTrue(r.matches());
        assertTrue(r.hints().isEmpty());
        assertEquals(0, r.difference().compareTo(BigDecimal.ZERO));
    }

    @Test void aCentApartDoesNotMatch() {
        assertFalse(SubLedgerRules.compare(n("100.01"), n("100.00"), 0, 0).matches());
    }

    @Test void theDifferenceIsLedgerMinusInvoices() {
        assertEquals(0, n("50").compareTo(SubLedgerRules.compare(n("150"), n("100"), 0, 0).difference()));
        assertEquals(0, n("-50").compareTo(SubLedgerRules.compare(n("100"), n("150"), 0, 0).difference()));
    }

    @Test void hintsNameFailedPostingsDraftsAndTheDirection() {
        var higher = SubLedgerRules.compare(n("150"), n("100"), 2, 1);
        assertTrue(higher.hints().get(0).contains("2 postings have failed"));
        assertTrue(higher.hints().get(1).contains("1 draft journal is not posted"));
        assertTrue(higher.hints().get(2).contains("ledger is higher"));
        var lower = SubLedgerRules.compare(n("100"), n("150"), 1, 0);
        assertTrue(lower.hints().get(0).contains("1 posting has failed"));
        assertTrue(lower.hints().get(1).contains("ledger is lower"));
        assertEquals(2, lower.hints().size());
    }

    @Test void nothingOnEitherSideMatches() {
        assertTrue(SubLedgerRules.compare(null, null, 0, 0).matches());
    }

    @Test void unpostedNoteSaysHowManyHowMuchAndWhatToDo() {
        assertNull(SubLedgerRules.unpostedNote(0, java.math.BigDecimal.ZERO, 0));
        assertTrue(SubLedgerRules.unpostedNote(1, new java.math.BigDecimal("115.00"), 1).contains("1 issued invoice has no journal"));
        assertTrue(SubLedgerRules.unpostedNote(3, new java.math.BigDecimal("300"), 3).contains("All are in Posting problems"));
        assertTrue(SubLedgerRules.unpostedNote(3, new java.math.BigDecimal("300"), 1).contains("1 of them is in Posting problems; the rest were never posted"));
        assertTrue(SubLedgerRules.unpostedNote(2, new java.math.BigDecimal("300"), 0).contains("nothing will post them"));
    }
}
