package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PremiumRulesTest {
    private static LocalDate d(String s) { return LocalDate.parse(s); }
    private static BigDecimal n(String s) { return new BigDecimal(s); }

    @Test void monthlyGivesTwelveForAYear() {
        var s = PremiumRules.schedule(d("2026-01-01"), d("2026-12-31"), "MONTHLY", n("100"));
        assertEquals(12, s.size());
        assertEquals(d("2026-12-01"), s.get(11).due());
    }
    @Test void monthEndIsClampedFromTheOriginalStartDay() {
        var s = PremiumRules.schedule(d("2026-01-31"), d("2027-01-30"), "MONTHLY", n("100"));
        assertEquals(d("2026-02-28"), s.get(1).due());
        assertEquals(d("2026-03-31"), s.get(2).due());
    }
    @Test void quarterlyGivesFour() {
        assertEquals(4, PremiumRules.schedule(d("2026-03-15"), d("2027-03-14"), "QUARTERLY", n("300")).size());
    }
    @Test void annualGivesOneOnTheStartDate() {
        var s = PremiumRules.schedule(d("2026-03-15"), d("2027-03-14"), "ANNUAL", n("1200"));
        assertEquals(1, s.size());
        assertEquals(d("2026-03-15"), s.get(0).due());
    }
    @Test void nothingForBadInput() {
        assertTrue(PremiumRules.schedule(d("2026-03-15"), d("2026-03-01"), "MONTHLY", n("1")).isEmpty());
        assertTrue(PremiumRules.schedule(null, d("2026-03-01"), "MONTHLY", n("1")).isEmpty());
    }
    @Test void paidDatesAreNotRecreated() {
        var all = PremiumRules.schedule(d("2026-01-01"), d("2026-03-31"), "MONTHLY", n("100"));
        assertEquals(2, PremiumRules.missing(all, Set.of(d("2026-01-01"))).size());
    }
    @Test void stateIsWorkedOutFromTheDate() {
        LocalDate today = d("2026-06-10");
        assertEquals("PAID", PremiumRules.state("PAID", d("2026-01-01"), today));
        assertEquals("CANCELLED", PremiumRules.state("CANCELLED", d("2026-01-01"), today));
        assertEquals("OVERDUE", PremiumRules.state("DUE", d("2026-06-09"), today));
        assertEquals("DUE_SOON", PremiumRules.state("DUE", d("2026-06-10"), today));
        assertEquals("DUE_SOON", PremiumRules.state("DUE", d("2026-06-17"), today));
        assertEquals("UPCOMING", PremiumRules.state("DUE", d("2026-06-18"), today));
    }
    @Test void paymentChecks() {
        LocalDate today = d("2026-06-10");
        assertNotNull(PremiumRules.paymentProblem(null, n("1"), today));
        assertNotNull(PremiumRules.paymentProblem(d("2026-06-11"), n("1"), today));
        assertNotNull(PremiumRules.paymentProblem(today, n("0"), today));
        assertNull(PremiumRules.paymentProblem(today, n("100"), today));
    }
    @Test void reviewIsDueAYearAfterTheLastOneOrAfterStart() {
        assertEquals(d("2027-02-01"), PremiumRules.reviewDue(null, d("2026-02-01")));
        assertEquals(d("2027-09-01"), PremiumRules.reviewDue(d("2026-09-01"), d("2026-02-01")));
    }
    @Test void reviewState() {
        LocalDate today = d("2026-06-10");
        assertEquals("OVERDUE", PremiumRules.reviewState(d("2026-06-09"), today));
        assertEquals("DUE_SOON", PremiumRules.reviewState(d("2026-07-10"), today));
        assertEquals("OK", PremiumRules.reviewState(d("2026-07-11"), today));
    }
    @Test void coverPercentAndUnderInsurance() {
        assertEquals(80, PremiumRules.coverPercent(n("800000"), n("1000000")));
        assertTrue(PremiumRules.underInsured(n("800000"), n("1000000")));
        assertFalse(PremiumRules.underInsured(n("900000"), n("1000000")));
        assertNull(PremiumRules.coverPercent(null, n("1000000")));
        assertNull(PremiumRules.coverPercent(n("1"), n("0")));
        assertFalse(PremiumRules.underInsured(null, n("1000000")));
    }
    @Test void reviewChecks() {
        LocalDate today = d("2026-06-10");
        assertNotNull(PremiumRules.reviewProblem(null, n("1"), null, today));
        assertNotNull(PremiumRules.reviewProblem(d("2026-07-01"), n("1"), null, today));
        assertNotNull(PremiumRules.reviewProblem(today, null, null, today));
        assertNotNull(PremiumRules.reviewProblem(today, n("1"), n("0"), today));
        assertNull(PremiumRules.reviewProblem(today, n("1000"), null, today));
    }

    @Test void csvCellsAreSafe() {
        assertEquals("", PremiumRules.csvCell(null));
        assertEquals("plain", PremiumRules.csvCell("plain"));
        assertEquals("'=SUM(A1)", PremiumRules.csvCell("=SUM(A1)"));
        assertEquals("'@x", PremiumRules.csvCell("@x"));
        assertEquals("\"a,b\"", PremiumRules.csvCell("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", PremiumRules.csvCell("say \"hi\""));
        assertEquals("a b", PremiumRules.csvCell("a\nb"));
    }
}
