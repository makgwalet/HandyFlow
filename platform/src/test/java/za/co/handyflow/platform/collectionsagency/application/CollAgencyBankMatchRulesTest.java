package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyBankMatchRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyBankMatchRules.Candidate;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyBankMatchRules.Line;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyBankMatchRules.Match;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyBankMatchRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static LocalDate day(int n) { return LocalDate.of(2026, 12, n); }
    private static Line line(int dayN, String ref, String desc, String amt) { return new Line("L", day(dayN), desc, ref, d(amt)); }
    private static Candidate cand(String id, int dayN, String amt, String ref) { return new Candidate(id, day(dayN), d(amt), ref); }

    @Test
    void sameAmountAndReferenceOnTheStatementIsExact() {
        Match m = CollAgencyBankMatchRules.match(line(3, "", "EFT J SMITH ACC-1234 PAYMENT", "500.00"), List.of(cand("r1", 2, "500.00", "acc-1234")), 3);
        assertEquals("EXACT", m.kind());
        assertEquals("r1", m.candidateId());
    }

    @Test
    void referencesCompareIgnoringCaseSpacesAndPunctuation() {
        Match m = CollAgencyBankMatchRules.match(line(3, "EFT 1234-A", "", "75.50"), List.of(cand("r1", 3, "75.50", "eft1234a")), 3);
        assertEquals("EXACT", m.kind());
    }

    @Test
    void aShortReferenceIsNotTrusted() {
        Match m = CollAgencyBankMatchRules.match(line(3, "", "payment 12", "50.00"), List.of(cand("r1", 3, "50.00", "12"), cand("r2", 20, "50.00", "x")), 3);
        assertEquals("SUGGESTED", m.kind()); // falls back to date: only r1 is within 3 days
        assertEquals("r1", m.candidateId());
    }

    @Test
    void sameAmountWithinTheDaysAndNoReferenceIsOnlyASuggestion() {
        Match m = CollAgencyBankMatchRules.match(line(5, "", "deposit", "200.00"), List.of(cand("r1", 3, "200.00", "ABCD1")), 3);
        assertEquals("SUGGESTED", m.kind());
    }

    @Test
    void twoEqualCandidatesAreNeverGuessed() {
        Match byDate = CollAgencyBankMatchRules.match(line(5, "", "deposit", "200.00"), List.of(cand("a", 4, "200.00", "AAAA1"), cand("b", 5, "200.00", "BBBB1")), 3);
        assertEquals("NONE", byDate.kind());
        Match byRef = CollAgencyBankMatchRules.match(line(5, "AAAA1 BBBB1", "", "200.00"), List.of(cand("a", 4, "200.00", "AAAA1"), cand("b", 5, "200.00", "BBBB1")), 3);
        assertEquals("NONE", byRef.kind());
    }

    @Test
    void differentAmountOrFarAwayDateOrMoneyOutIsNoMatch() {
        assertEquals("NONE", CollAgencyBankMatchRules.match(line(3, "ACC1234", "", "500.01"), List.of(cand("r1", 3, "500.00", "ACC1234")), 3).kind());
        assertEquals("NONE", CollAgencyBankMatchRules.match(line(20, "", "x", "500.00"), List.of(cand("r1", 3, "500.00", "NOPE1")), 3).kind());
        assertEquals("NONE", CollAgencyBankMatchRules.match(line(3, "ACC1234", "", "-500.00"), List.of(cand("r1", 3, "500.00", "ACC1234")), 3).kind());
    }

    @Test
    void aManualLinkNeedsMatchingAmountsAndAFreeReceipt() {
        assertNull(CollAgencyBankMatchRules.manualProblem(d("10"), d("10.00"), "UNMATCHED", false, false, true));
        assertNotNull(CollAgencyBankMatchRules.manualProblem(d("10"), d("11"), "UNMATCHED", false, false, true));
        assertNotNull(CollAgencyBankMatchRules.manualProblem(d("10"), d("10"), "MATCHED", false, false, true));
        assertNotNull(CollAgencyBankMatchRules.manualProblem(d("10"), d("10"), "UNMATCHED", true, false, true));
        assertNotNull(CollAgencyBankMatchRules.manualProblem(d("10"), d("10"), "UNMATCHED", false, true, true));
        assertNotNull(CollAgencyBankMatchRules.manualProblem(d("10"), d("10"), "UNMATCHED", false, false, false));
    }

    @Test
    void reImportingTheSameFileGivesTheSameFingerprintsButRepeatsInOneFileDiffer() {
        var lines = List.of(line(3, "A", "x", "10.00"), line(3, "A", "x", "10.00"), line(4, "B", "y", "5.00"));
        var first = CollAgencyBankMatchRules.fingerprints(lines);
        var second = CollAgencyBankMatchRules.fingerprints(lines);
        assertEquals(first, second);
        assertFalse(first.get(0).equals(first.get(1)));
        assertEquals(3, first.stream().distinct().count());
    }

    @Test
    void summaryShowsTheDifference() {
        assertTrue(CollAgencyBankMatchRules.summary(d("1000.00"), d("1000")).agrees());
        var s = CollAgencyBankMatchRules.summary(d("1000.00"), d("1250.50"));
        assertFalse(s.agrees());
        assertEquals(0, d("250.50").compareTo(s.difference()));
    }
}
