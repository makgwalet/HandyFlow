package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ReportPeriodRulesTest {

    private static LocalDate d(String s) { return LocalDate.parse(s); }

    @Test void thePriorPeriodIsTheSameLengthEndingTheDayBefore() {
        LocalDate[] p = ReportPeriodRules.previous(d("2026-03-01"), d("2026-03-31"), ReportPeriodRules.PRIOR_PERIOD);
        assertEquals(d("2026-01-29"), p[0]);
        assertEquals(d("2026-02-28"), p[1]);
    }

    @Test void aOneDayPeriodComparesWithTheDayBefore() {
        LocalDate[] p = ReportPeriodRules.previous(d("2026-03-05"), d("2026-03-05"), ReportPeriodRules.PRIOR_PERIOD);
        assertEquals(d("2026-03-04"), p[0]);
        assertEquals(d("2026-03-04"), p[1]);
    }

    @Test void thePriorYearIsTheSameDatesAYearEarlier() {
        LocalDate[] p = ReportPeriodRules.previous(d("2026-03-01"), d("2026-08-15"), ReportPeriodRules.PRIOR_YEAR);
        assertEquals(d("2025-03-01"), p[0]);
        assertEquals(d("2025-08-15"), p[1]);
    }

    @Test void aMonthEndStaysAMonthEndAYearEarlier() {
        LocalDate[] p = ReportPeriodRules.previous(d("2025-03-01"), d("2025-02-28"), ReportPeriodRules.PRIOR_YEAR);
        assertEquals(d("2024-02-29"), p[1], "28 Feb 2025 is a month end, so is 29 Feb 2024");
        LocalDate[] q = ReportPeriodRules.previous(d("2024-03-01"), d("2024-02-29"), ReportPeriodRules.PRIOR_YEAR);
        assertEquals(d("2023-02-28"), q[1]);
    }

    @Test void aMidMonthDateIsNotMovedToMonthEnd() {
        LocalDate[] p = ReportPeriodRules.previous(d("2025-02-01"), d("2025-02-27"), ReportPeriodRules.PRIOR_YEAR);
        assertEquals(d("2024-02-27"), p[1]);
    }

    @Test void badRequestsAreRefused() {
        assertNull(ReportPeriodRules.comparisonProblem(d("2026-01-01"), d("2026-01-31"), "PRIOR_YEAR"));
        assertNotNull(ReportPeriodRules.comparisonProblem(d("2026-02-01"), d("2026-01-31"), "PRIOR_YEAR"));
        assertNotNull(ReportPeriodRules.comparisonProblem(d("2026-01-01"), d("2026-01-31"), "LAST_WEEK"));
        assertNotNull(ReportPeriodRules.comparisonProblem(d("2026-01-01"), d("2026-01-31"), null));
        assertNotNull(ReportPeriodRules.comparisonProblem(null, d("2026-01-31"), "PRIOR_YEAR"));
    }

    @Test void aMonthlySummaryIsBoundedButAnEmptyOneIsAllowed() {
        assertNull(ReportPeriodRules.summaryMonthsProblem(6));
        assertNull(ReportPeriodRules.summaryMonthsProblem(36));
        assertNull(ReportPeriodRules.summaryMonthsProblem(0));
        assertNull(ReportPeriodRules.summaryMonthsProblem(-1));
        assertNotNull(ReportPeriodRules.summaryMonthsProblem(37));
        assertNotNull(ReportPeriodRules.summaryMonthsProblem(Integer.MAX_VALUE));
    }
}
