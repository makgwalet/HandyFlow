package za.co.handyflow.platform.earthmoving;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.earthmoving.domain.model.HireRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class HireRunQuantityTest {

    // ── P0-2: the monthly run must not over-bill weekly and monthly hires ───────────────────────────────────────

    /** Bills a hire the way the monthly run does: one slice per calendar month. */
    private static java.math.BigDecimal runTotal(String basis, LocalDate start, LocalDate end) {
        java.math.BigDecimal sum = java.math.BigDecimal.ZERO;
        for (java.time.YearMonth m = java.time.YearMonth.from(start); !m.isAfter(java.time.YearMonth.from(end)); m = m.plusMonths(1)) {
            LocalDate from = start.isAfter(m.atDay(1)) ? start : m.atDay(1);
            LocalDate to = end.isBefore(m.atEndOfMonth()) ? end : m.atEndOfMonth();
            sum = sum.add(HireRules.runQuantity(basis, start, from, to));
        }
        return sum;
    }

    @Test
    void aThirteenWeekHireIsBilledThirteenWeeksNotFifteen() {
        assertEquals(0, new java.math.BigDecimal("13.00").compareTo(runTotal("WEEKLY", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30))));
    }

    @Test
    void aTenDayMonthlyHireIsNotBilledTwoMonths() {
        // 25 Oct to 3 Nov: 7/31 + 3/30 of a month, about a third, not 2
        assertEquals(0, new java.math.BigDecimal("0.33").compareTo(runTotal("MONTHLY", LocalDate.of(2026, 10, 25), LocalDate.of(2026, 11, 3))));
    }

    @Test
    void wholeCalendarMonthsAreExactlyOneMonthEach() {
        assertEquals(0, new java.math.BigDecimal("3.00").compareTo(runTotal("MONTHLY", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30))));
        assertEquals(0, new java.math.BigDecimal("1.00").compareTo(HireRules.runQuantity("MONTHLY", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31))));
    }

    @Test
    void slicesAddUpToTheWholeHireForAnyStartAndLength() {
        for (int startOffset = 0; startOffset < 120; startOffset += 7) {
            for (int length = 1; length < 400; length += 13) {
                LocalDate start = LocalDate.of(2026, 1, 1).plusDays(startOffset);
                LocalDate end = start.plusDays(length - 1);
                java.math.BigDecimal weeks = new java.math.BigDecimal(HireRules.days(start, end)).divide(new java.math.BigDecimal(7), 2, java.math.RoundingMode.HALF_UP);
                assertEquals(0, weeks.compareTo(runTotal("WEEKLY", start, end)));
                // monthly: each day is worth 1/28 to 1/31 of a month, so the total sits between days/31 and days/28 (plus a cent of rounding)
                java.math.BigDecimal days = new java.math.BigDecimal(HireRules.days(start, end));
                java.math.BigDecimal monthly = runTotal("MONTHLY", start, end);
                assertTrue(monthly.compareTo(days.divide(new java.math.BigDecimal(31), 2, java.math.RoundingMode.DOWN).subtract(new java.math.BigDecimal("0.01"))) >= 0);
                assertTrue(monthly.compareTo(days.divide(new java.math.BigDecimal(28), 2, java.math.RoundingMode.UP).add(new java.math.BigDecimal("0.01"))) <= 0);
            }
        }
    }

    @Test
    void aDailyHireIsStillCountedByDays() {
        assertEquals(0, new java.math.BigDecimal("30.00").compareTo(HireRules.runQuantity("DAILY", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30))));
    }
}
