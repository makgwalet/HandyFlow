package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.accounting.domain.rules.FinancialYearRules.*;

class FinancialYearRulesTest {

    @Test void aJanuaryYearStartsOnThe1stOfJanuary() {
        assertEquals(LocalDate.of(2026, 1, 1), startOf(LocalDate.of(2026, 11, 23), 1));
        assertEquals(LocalDate.of(2026, 1, 1), startOf(LocalDate.of(2026, 1, 1), 1));
    }

    @Test void aMarchYearEndRunsFromMarch() {
        assertEquals(LocalDate.of(2026, 3, 1), startOf(LocalDate.of(2026, 11, 23), 3));
        assertEquals(LocalDate.of(2026, 3, 1), startOf(LocalDate.of(2026, 3, 1), 3));
    }

    @Test void beforeTheStartMonthTheYearBeganLastCalendarYear() {
        assertEquals(LocalDate.of(2025, 3, 1), startOf(LocalDate.of(2026, 2, 28), 3));
        assertEquals(LocalDate.of(2025, 3, 1), startOf(LocalDate.of(2026, 1, 15), 3));
    }

    @Test void theLastDayOfTheYearIsTheDayBeforeTheNextStart() {
        assertEquals(LocalDate.of(2027, 2, 28), endOf(LocalDate.of(2026, 3, 1)));
        assertEquals(LocalDate.of(2026, 12, 31), endOf(LocalDate.of(2026, 1, 1)));
    }

    @Test void monthsOutsideOneToTwelveAreRefused() {
        assertNotNull(monthProblem(0));
        assertNotNull(monthProblem(13));
        assertNotNull(monthProblem(null));
        assertNull(monthProblem(1));
        assertNull(monthProblem(12));
        assertThrows(IllegalArgumentException.class, () -> startOf(LocalDate.of(2026, 1, 1), 13));
    }
}
