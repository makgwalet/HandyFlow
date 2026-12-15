package za.co.handyflow.platform.bookings;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookings.domain.model.ReportRules;
import za.co.handyflow.platform.bookings.domain.model.ReportRules.Count;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReportRulesTest {

    @Test void theRangeMustMakeSense() {
        assertNull(ReportRules.problem(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
        assertNull(ReportRules.problem(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1)));
        assertEquals("Choose the first and last day.", ReportRules.problem(null, LocalDate.of(2026, 12, 1)));
        assertTrue(ReportRules.problem(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1)).contains("before"));
        assertNull(ReportRules.problem(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
        assertTrue(ReportRules.problem(LocalDate.of(2025, 12, 1), LocalDate.of(2026, 12, 31)).contains("one year"));
    }

    @Test void percentagesHaveOneDecimalAndNoRateWithoutBase() {
        assertEquals(12.5, ReportRules.percent(1, 8));
        assertEquals(33.3, ReportRules.percent(1, 3));
        assertNull(ReportRules.percent(0, 0));
        assertEquals(0.0, ReportRules.percent(0, 5));
    }

    @Test void noShowRateCountsOnlyAppointmentsThatHappened() {
        assertEquals(10.0, ReportRules.noShowPercent(9, 1));
        assertNull(ReportRules.noShowPercent(0, 0));
        assertEquals(100.0, ReportRules.noShowPercent(0, 2));
    }

    @Test void hoursAndRevenuePerHour() {
        assertEquals(1.5, ReportRules.hours(90));
        assertEquals(0.3, ReportRules.hours(20));
        assertEquals(new BigDecimal("300.00"), ReportRules.revenuePerHour(new BigDecimal("450.00"), 90));
        assertNull(ReportRules.revenuePerHour(new BigDecimal("450.00"), 0));
        assertNull(ReportRules.revenuePerHour(null, 60));
        assertEquals(new BigDecimal("150.00"), ReportRules.average(new BigDecimal("450.00"), 3));
        assertNull(ReportRules.average(BigDecimal.TEN, 0));
    }

    @Test void busiestTakesTheHighestAndTheLowestKeyOnATie() {
        assertEquals(3, ReportRules.busiest(List.of(new Count(1, 2), new Count(3, 5), new Count(5, 5))));
        assertNull(ReportRules.busiest(List.of(new Count(1, 0), new Count(2, 0))));
        assertNull(ReportRules.busiest(List.of()));
    }

    @Test void fillGivesEveryKeyInOrder() {
        List<Count> f = ReportRules.fill(List.of(new Count(3, 2), new Count(1, 1)), 1, 4);
        assertEquals(List.of(new Count(1, 1), new Count(2, 0), new Count(3, 2), new Count(4, 0)), f);
    }
}
