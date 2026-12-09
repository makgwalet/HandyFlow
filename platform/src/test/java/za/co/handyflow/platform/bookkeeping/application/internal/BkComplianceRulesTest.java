package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BkComplianceRulesTest {
    private static LocalDate d(String s) { return LocalDate.parse(s); }

    @Test void monthlyFallsEveryMonthAndClampsToMonthEnd() {
        assertEquals(List.of(d("2026-01-31"), d("2026-02-28"), d("2026-03-31")),
                BkComplianceRules.occurrences("MONTHLY", 31, null, null, d("2026-01-01"), d("2026-03-31")));
    }
    @Test void quarterlyFollowsTheAnchorMonth() {
        assertEquals(List.of(d("2026-02-25"), d("2026-05-25"), d("2026-08-25"), d("2026-11-25")),
                BkComplianceRules.occurrences("QUARTERLY", 25, 2, null, d("2026-01-01"), d("2026-12-31")));
        assertEquals(List.of(d("2026-01-15"), d("2026-04-15")),
                BkComplianceRules.occurrences("QUARTERLY", 15, 10, null, d("2026-01-01"), d("2026-05-31")));
    }
    @Test void annualFallsOncePerYear() {
        assertEquals(List.of(d("2026-06-30"), d("2027-06-30")), BkComplianceRules.occurrences("ANNUAL", 30, 6, null, d("2026-01-01"), d("2027-12-31")));
    }
    @Test void onceIsOnlyInsideTheWindow() {
        assertEquals(List.of(d("2026-12-20")), BkComplianceRules.occurrences("ONCE", null, null, d("2026-12-20"), d("2026-12-01"), d("2026-12-31")));
        assertTrue(BkComplianceRules.occurrences("ONCE", null, null, d("2026-12-20"), d("2027-01-01"), d("2027-01-31")).isEmpty());
    }
    @Test void windowEdgesAreIncluded() {
        assertEquals(List.of(d("2026-12-10")), BkComplianceRules.occurrences("MONTHLY", 10, null, null, d("2026-12-10"), d("2026-12-10")));
        assertTrue(BkComplianceRules.occurrences("MONTHLY", 10, null, null, d("2026-12-11"), d("2027-01-09")).isEmpty());
    }
    @Test void stateReflectsDoneOverdueAndSoon() {
        LocalDate today = d("2026-12-09");
        assertEquals("DONE", BkComplianceRules.state(d("2026-12-01"), today, true));
        assertEquals("OVERDUE", BkComplianceRules.state(d("2026-12-08"), today, false));
        assertEquals("DUE_SOON", BkComplianceRules.state(d("2026-12-09"), today, false));
        assertEquals("DUE_SOON", BkComplianceRules.state(d("2026-12-16"), today, false));
        assertEquals("UPCOMING", BkComplianceRules.state(d("2026-12-17"), today, false));
    }
    @Test void itemsAreChecked() {
        assertNull(BkComplianceRules.itemProblem("Return", "MONTHLY", 25, null, null));
        assertNull(BkComplianceRules.itemProblem("Annual filing", "ANNUAL", 30, 6, null));
        assertNull(BkComplianceRules.itemProblem("Renewal", "ONCE", null, null, d("2026-12-20")));
        assertNotNull(BkComplianceRules.itemProblem("x", "MONTHLY", 25, null, null));
        assertNotNull(BkComplianceRules.itemProblem("Return", "WEEKLY", 25, null, null));
        assertNotNull(BkComplianceRules.itemProblem("Return", "MONTHLY", 32, null, null));
        assertNotNull(BkComplianceRules.itemProblem("Return", "QUARTERLY", 25, null, null));
        assertNotNull(BkComplianceRules.itemProblem("Renewal", "ONCE", null, null, null));
    }
}
