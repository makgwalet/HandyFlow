package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.SampleRules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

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

    private static List<SampleRules.Line> pop(int n) {
        List<SampleRules.Line> l = new ArrayList<>();
        for (int i = n; i >= 1; i--) l.add(new SampleRules.Line("R" + String.format("%03d", i), null, d("10")));
        return l;
    }

    @Test
    void sameSeedGivesSameItems_whateverTheOrderPasted() {
        List<SampleRules.Line> a = SampleRules.sortedPopulation(pop(100));
        List<SampleRules.Line> shuffled = new ArrayList<>(pop(100));
        java.util.Collections.shuffle(shuffled, new java.util.Random(7));
        List<SampleRules.Line> b = SampleRules.sortedPopulation(shuffled);
        List<SampleRules.Line> x = SampleRules.pick(a, "RANDOM", 10, 42L);
        List<SampleRules.Line> y = SampleRules.pick(b, "RANDOM", 10, 42L);
        assertEquals(x, y);
        assertEquals(10, x.size());
        assertEquals(10, x.stream().map(SampleRules.Line::ref).distinct().toList().size());
        assertFalse(x.equals(SampleRules.pick(a, "RANDOM", 10, 43L)));
        assertEquals(SampleRules.populationHash(a), SampleRules.populationHash(b));
        assertEquals(64, SampleRules.populationHash(a).length());
    }

    @Test
    void systematicTakesEveryKthItem() {
        List<SampleRules.Line> a = SampleRules.sortedPopulation(pop(100));
        List<SampleRules.Line> x = SampleRules.pick(a, "SYSTEMATIC", 10, 5L);
        assertEquals(10, x.size());
        int first = Integer.parseInt(x.get(0).ref().substring(1));
        for (int k = 0; k < 10; k++) assertEquals(first + 10 * k, Integer.parseInt(x.get(k).ref().substring(1)));
        assertTrue(first >= 1 && first <= 10);
        assertEquals(7, SampleRules.pick(SampleRules.sortedPopulation(pop(7)), "SYSTEMATIC", 7, 1L).size());
    }

    @Test
    void checksTheSelectionRequest() {
        assertNull(SampleRules.selectProblem("RANDOM", 5, 10));
        assertNotNull(SampleRules.selectProblem("JUDGMENTAL", 5, 10));
        assertNotNull(SampleRules.selectProblem("RANDOM", 0, 10));
        assertNotNull(SampleRules.selectProblem("RANDOM", 11, 10));
        assertNotNull(SampleRules.selectProblem("RANDOM", 1, 0));
        assertNotNull(SampleRules.duplicateProblem(SampleRules.parse("a,x\nA,y").lines()));
        assertNull(SampleRules.duplicateProblem(SampleRules.parse("a\nb").lines()));
        assertNull(SampleRules.populationValue(SampleRules.parse("a,x,1\nb").lines()));
        assertEquals(0, d("3").compareTo(SampleRules.populationValue(SampleRules.parse("a,x,1\nb,y,2").lines())));
        assertTrue(SampleRules.basisText("RANDOM", 5, 50, 9L, "Debtors").contains("seed 9"));
    }

    private static List<SampleRules.Line> money() {
        List<SampleRules.Line> l = new ArrayList<>();
        l.add(new SampleRules.Line("A01", null, d("1000")));
        for (int i = 2; i <= 20; i++) l.add(new SampleRules.Line("A" + String.format("%02d", i), null, d("10")));
        return l;
    }

    @Test
    void monetaryUnitAlwaysTakesItemsAtLeastTheInterval() {
        List<SampleRules.Line> a = SampleRules.sortedPopulation(money());
        assertEquals(0, d("238.000000").compareTo(SampleRules.monetaryInterval(a, 5)));
        for (long seed = 1; seed <= 50; seed++) {
            List<SampleRules.Line> x = SampleRules.pick(a, "MONETARY_UNIT", 5, seed);
            assertTrue(x.stream().anyMatch(l -> l.ref().equals("A01")));
            assertTrue(x.size() >= 1 && x.size() <= 5);
            assertEquals(x, SampleRules.pick(a, "MONETARY_UNIT", 5, seed));
        }
    }

    @Test
    void monetaryUnitSpreadsAcrossEqualItemsAndNeedsAmounts() {
        List<SampleRules.Line> eq = new ArrayList<>();
        for (int i = 1; i <= 100; i++) eq.add(new SampleRules.Line("R" + String.format("%03d", i), null, d("10")));
        List<SampleRules.Line> x = SampleRules.pick(SampleRules.sortedPopulation(eq), "MONETARY_UNIT", 10, 9L);
        assertEquals(10, x.size());
        assertNull(SampleRules.monetaryProblem(eq));
        assertNull(SampleRules.selectProblem("MONETARY_UNIT", 10, 100));
        List<SampleRules.Line> bad = new ArrayList<>(eq);
        bad.add(new SampleRules.Line("Z", null, null));
        assertTrue(SampleRules.monetaryProblem(bad).contains("amount on every line"));
        bad.set(bad.size() - 1, new SampleRules.Line("Z", null, d("0")));
        assertTrue(SampleRules.monetaryProblem(bad).contains("above nil"));
        assertTrue(SampleRules.basisText("MONETARY_UNIT", 10, 100, 9L, null).contains("Monetary-unit"));
    }

    @Test
    void highValueTakesEveryLargeItemPlusRandomFromTheRest() {
        List<SampleRules.Line> a = SampleRules.sortedPopulation(money());
        assertNull(SampleRules.highValueProblem(a, d("500"), 3));
        List<SampleRules.Line> x = SampleRules.pickHighValue(a, d("500"), 3, 11L);
        assertEquals(4, x.size());
        assertTrue(x.stream().anyMatch(l -> l.ref().equals("A01")));
        assertEquals(x, SampleRules.pickHighValue(a, d("500"), 3, 11L));
        assertFalse(x.equals(SampleRules.pickHighValue(a, d("500"), 3, 12L)));
        assertEquals(1, SampleRules.pickHighValue(a, d("500"), 0, 1L).size());
        assertEquals(20, SampleRules.pickHighValue(a, d("10"), 0, 1L).size());
        assertTrue(SampleRules.highValueBasis(d("500.00"), 1, 3, 20, 11L, null).contains("All 1 items at or above 500"));
    }

    @Test
    void highValueRefusesBadInput() {
        List<SampleRules.Line> a = money();
        assertNotNull(SampleRules.highValueProblem(a, null, 3));
        assertNotNull(SampleRules.highValueProblem(a, d("0"), 3));
        assertNotNull(SampleRules.highValueProblem(a, d("500"), 20));
        assertNotNull(SampleRules.highValueProblem(a, d("500"), -1));
        assertNotNull(SampleRules.highValueProblem(a, d("5000"), 0));
        List<SampleRules.Line> bad = new ArrayList<>(a);
        bad.add(new SampleRules.Line("Z", null, null));
        assertTrue(SampleRules.highValueProblem(bad, d("500"), 1).contains("amount on every line"));
    }

    private static List<SampleRules.Line> pop() {
        List<SampleRules.Line> l = new ArrayList<>();
        for (int i = 1; i <= 20; i++) l.add(new SampleRules.Line("S" + String.format("%02d", i), null, d(String.valueOf(i * 100))));   // 100 .. 2000
        return SampleRules.sortedPopulation(l);
    }

    @Test
    void bandLimitsMustBeNumbersAboveNilAndGoUp() {
        assertNull(SampleRules.bandsProblem("500, 1500"));
        assertNotNull(SampleRules.bandsProblem(""));
        assertNotNull(SampleRules.bandsProblem("abc"));
        assertNotNull(SampleRules.bandsProblem("0, 100"));
        assertNotNull(SampleRules.bandsProblem("500, 500"));
        assertNotNull(SampleRules.bandsProblem("900, 500"));
        assertNotNull(SampleRules.bandsProblem("1,2,3,4,5,6,7,8,9,10"));
    }

    @Test
    void strataAreBelowTheFirstLimitBetweenAndAtOrAboveTheLast() {
        var bands = SampleRules.parseBands("500, 1500");
        assertEquals(0, SampleRules.stratum(d("499.99"), bands));
        assertEquals(1, SampleRules.stratum(d("500"), bands));
        assertEquals(1, SampleRules.stratum(d("1499"), bands));
        assertEquals(2, SampleRules.stratum(d("1500"), bands));
        int[] c = SampleRules.stratumCounts(pop(), bands);
        assertEquals(4, c[0]);   // 100..400
        assertEquals(10, c[1]);  // 500..1400
        assertEquals(6, c[2]);   // 1500..2000
    }

    @Test
    void stratifiedNeedsOneNumberPerStratumNotMoreThanItHoldsAndAnAmountEverywhere() {
        List<SampleRules.Line> p = pop();
        assertNull(SampleRules.stratifiedProblem(p, "500, 1500", "4, 3, 2"));
        assertTrue(SampleRules.stratifiedProblem(p, "500, 1500", "4, 3").contains("3 numbers"));
        assertTrue(SampleRules.stratifiedProblem(p, "500, 1500", "5, 3, 2").contains("holds 4"));
        assertNotNull(SampleRules.stratifiedProblem(p, "500, 1500", "0, 0, 0"));
        assertNotNull(SampleRules.stratifiedProblem(p, "500, 1500", "-1, 3, 2"));
        List<SampleRules.Line> noAmt = new ArrayList<>(p);
        noAmt.add(new SampleRules.Line("Z", null, null));
        assertTrue(SampleRules.stratifiedProblem(noAmt, "500, 1500", "1,1,1").contains("amount on every line"));
    }

    @Test
    void stratifiedDrawsTheStatedNumberFromEachStratumRepeatablyAndTakesAllWhenAsked() {
        List<SampleRules.Line> p = pop();
        var bands = SampleRules.parseBands("500, 1500");
        var sizes = SampleRules.parseSizes("4, 3, 2");
        var a = SampleRules.pickStratified(p, bands, sizes, 42L);
        var b = SampleRules.pickStratified(p, bands, sizes, 42L);
        assertEquals(a, b);
        assertEquals(9, a.size());
        int[] per = new int[3];
        for (var l : a) per[SampleRules.stratum(l.amount(), bands)]++;
        assertEquals(4, per[0]);
        assertEquals(3, per[1]);
        assertEquals(2, per[2]);
        String basis = SampleRules.stratifiedBasis(bands, sizes, SampleRules.stratumCounts(p, bands), p.size(), 42L, null);
        assertTrue(basis.contains("below 500: 4 of 4 (all)"));
        assertTrue(basis.contains("500 to below 1500: 3 of 10"));
        assertTrue(basis.contains("1500 and above: 2 of 6"));
        assertTrue(basis.contains("seed 42"));
    }
}
