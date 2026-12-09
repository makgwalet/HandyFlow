package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class BkDeadlineRulesTest {
    @Test void dueOnTheDayOfTheNextMonth() {
        assertEquals(LocalDate.of(2026, 11, 10), BkDeadlineRules.dueDate(LocalDate.of(2026, 10, 1), 10));
        assertEquals(LocalDate.of(2027, 1, 5), BkDeadlineRules.dueDate(LocalDate.of(2026, 12, 17), 5));
    }
    @Test void overdueCountsDaysPastDue() {
        assertEquals(0, BkDeadlineRules.overdueDays(LocalDate.of(2026, 11, 1), 10, LocalDate.of(2026, 12, 9)));
        assertEquals(0, BkDeadlineRules.overdueDays(LocalDate.of(2026, 11, 1), 10, LocalDate.of(2026, 12, 10)));
        assertEquals(1, BkDeadlineRules.overdueDays(LocalDate.of(2026, 11, 1), 10, LocalDate.of(2026, 12, 11)));
        assertEquals(29, BkDeadlineRules.overdueDays(LocalDate.of(2026, 10, 1), 10, LocalDate.of(2026, 12, 9)));
    }
    @Test void noOpenMonthIsNeverOverdue() { assertEquals(0, BkDeadlineRules.overdueDays(null, 10, LocalDate.of(2026, 12, 9))); }
    @Test void dueDayIsChecked() {
        assertNull(BkDeadlineRules.dueDayProblem(10));
        assertNotNull(BkDeadlineRules.dueDayProblem(0));
        assertNotNull(BkDeadlineRules.dueDayProblem(29));
        assertNotNull(BkDeadlineRules.dueDayProblem(null));
    }
}
