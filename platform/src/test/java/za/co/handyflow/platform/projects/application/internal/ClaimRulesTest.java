package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.application.internal.ClaimRules.LineInput;
import za.co.handyflow.platform.projects.application.internal.ClaimRules.Totals;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ClaimRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static void eq(String expected, BigDecimal actual) { assertEquals(0, d(expected).compareTo(actual)); }
    private static LineInput line(int n, String contract, String prev, String cum) {
        return new LineInput(UUID.randomUUID(), n, d(contract), d(prev), d(cum));
    }

    @Test
    void firstClaimTakesRetentionOffTheGross() {
        Totals t = ClaimRules.compute(List.of(line(1, "100000", "0", "40000"), line(2, "50000", "0", "10000")), d("10"), null);
        eq("50000", t.gross()); eq("5000", t.retention()); eq("45000", t.net()); eq("45000", t.due());
    }

    @Test
    void laterClaimAsksOnlyForTheDifferenceInNet() {
        // gross 80 000 at 10 % = net 72 000; the first claim's net was 45 000
        Totals t = ClaimRules.compute(List.of(line(1, "100000", "40000", "70000"), line(2, "50000", "10000", "10000")), d("10"), d("45000"));
        eq("80000", t.gross()); eq("8000", t.retention()); eq("72000", t.net()); eq("27000", t.due());
    }

    @Test
    void roundsToCents() {
        Totals t = ClaimRules.compute(List.of(line(1, "1000", "0", "333.33")), d("5"), null);
        eq("16.67", t.retention()); eq("316.66", t.net());
    }

    @Test
    void zeroRetentionWhenNoneSet() {
        Totals t = ClaimRules.compute(List.of(line(1, "1000", "0", "500")), null, null);
        eq("0", t.retention()); eq("500", t.due());
    }

    @Test
    void catchesBadLineAmounts() {
        List<String> p = ClaimRules.lineProblems(List.of(line(1, "1000", "0", "1500"), line(2, "1000", "600", "500"), line(3, "1000", "0", "-1"), line(4, "1000", "0", "1000")));
        assertEquals(3, p.size());
        assertTrue(p.get(0).startsWith("Line 1"));
        assertTrue(p.get(1).contains("already claimed"));
        assertTrue(p.get(2).startsWith("Line 3"));
    }

    @Test
    void retentionMustBeAPercentage() {
        assertNull(ClaimRules.retentionProblem(d("10")));
        assertNull(ClaimRules.retentionProblem(null));
        assertNotNull(ClaimRules.retentionProblem(d("-1")));
        assertNotNull(ClaimRules.retentionProblem(d("101")));
    }

    @Test
    void onlyANonEmptyNonNegativeDraftCanBeSubmitted() {
        Totals ok = new Totals(d("100"), d("10"), d("90"), d("90"));
        assertNull(ClaimRules.submitProblem("DRAFT", ok));
        assertNotNull(ClaimRules.submitProblem("SUBMITTED", ok));
        assertNotNull(ClaimRules.submitProblem("DRAFT", new Totals(d("0"), d("0"), d("0"), d("0"))));
        assertNotNull(ClaimRules.submitProblem("DRAFT", new Totals(d("100"), d("50"), d("50"), d("-10"))));
    }

    @Test
    void aContractLineCannotBeCutBelowWhatIsClaimed() {
        assertNull(ClaimRules.reduceProblem(d("500"), d("500")));
        assertNotNull(ClaimRules.reduceProblem(d("400"), d("500")));
        assertNotNull(ClaimRules.reduceProblem(d("-1"), d("0")));
    }
}
