package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DashboardRulesTest {

    @Test
    void sixMonthsEndingAtNovemberCrossTheYearEnd() {
        List<YearMonth> m = DashboardRules.monthsEndingAt(YearMonth.of(2026, 11), 6);
        assertEquals(6, m.size());
        assertEquals(YearMonth.of(2026, 6), m.get(0));
        assertEquals(YearMonth.of(2026, 11), m.get(5));
        assertEquals(YearMonth.of(2025, 12), DashboardRules.monthsEndingAt(YearMonth.of(2026, 3), 4).get(0));
    }

    @Test
    void changePercentNeedsSomethingToCompareWith() {
        assertEquals(new BigDecimal("8.7"), DashboardRules.changePercent(new BigDecimal("1087"), new BigDecimal("1000")));
        assertEquals(new BigDecimal("-50.0"), DashboardRules.changePercent(new BigDecimal("500"), new BigDecimal("1000")));
        assertNull(DashboardRules.changePercent(new BigDecimal("500"), BigDecimal.ZERO));
        assertNull(DashboardRules.changePercent(new BigDecimal("500"), null));
    }

    @Test
    void complianceRateIsNullWhenNothingWasDue() {
        assertNull(DashboardRules.complianceRate(0, 0));
        assertEquals(new BigDecimal("75.0"), DashboardRules.complianceRate(3, 4));
        assertEquals(new BigDecimal("100.0"), DashboardRules.complianceRate(12, 12));
    }

    @Test
    void healthNeedsAttentionForAnOverdueDeadlineOrAStuckRun() {
        assertEquals(DashboardRules.ON_TRACK, DashboardRules.health(0, 0));
        assertEquals(DashboardRules.ATTENTION, DashboardRules.health(1, 0));
        assertEquals(DashboardRules.ATTENTION, DashboardRules.health(0, 2));
    }

    @Test
    void openStatusesAreTheWorkInProgressOnes() {
        assertTrue(DashboardRules.isOpen("DRAFT"));
        assertTrue(DashboardRules.isOpen("AWAITING_CLIENT"));
        assertFalse(DashboardRules.isOpen("FINALISED"));
        assertFalse(DashboardRules.isOpen("REVERSED"));
        assertFalse(DashboardRules.isOpen(null));
    }
}
