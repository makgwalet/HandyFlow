package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PeriodCloseRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    @Test void aFinishedMonthWithEverythingPostedMayBeClosed() {
        assertNull(PeriodCloseRules.closeProblem(2026, 11, "OPEN", 0, TODAY));
        assertNull(PeriodCloseRules.closeProblem(2026, 11, null, 0, TODAY));
    }

    @Test void thisMonthAndFutureMonthsCannotBeClosed() {
        assertNotNull(PeriodCloseRules.closeProblem(2026, 12, "OPEN", 0, TODAY));
        assertNotNull(PeriodCloseRules.closeProblem(2027, 1, "OPEN", 0, TODAY));
    }

    @Test void theMonthCanBeClosedTheDayAfterItsLastDay() {
        assertNull(PeriodCloseRules.closeProblem(2026, 11, "OPEN", 0, LocalDate.of(2026, 12, 1)));
        assertNotNull(PeriodCloseRules.closeProblem(2026, 11, "OPEN", 0, LocalDate.of(2026, 11, 30)));
    }

    @Test void unpostedJournalsBlockTheClose() {
        String one = PeriodCloseRules.closeProblem(2026, 11, "OPEN", 1, TODAY);
        assertTrue(one.contains("1 journal in this month is"));
        assertTrue(PeriodCloseRules.closeProblem(2026, 11, "OPEN", 3, TODAY).contains("3 journals"));
    }

    @Test void anAlreadyClosedMonthIsRefused() {
        assertEquals("This month is already closed", PeriodCloseRules.closeProblem(2026, 11, "LOCKED", 0, TODAY));
    }

    @Test void badMonthIsRefused() {
        assertNotNull(PeriodCloseRules.closeProblem(2026, 13, "OPEN", 0, TODAY));
        assertNotNull(PeriodCloseRules.closeProblem(2026, 0, "OPEN", 0, TODAY));
    }

    @Test void onlyAClosedMonthCanBeReopenedAndNeedsAReason() {
        assertEquals("This month is not closed", PeriodCloseRules.reopenProblem("OPEN", "A late invoice was found"));
        assertEquals("This month is not closed", PeriodCloseRules.reopenProblem(null, "A late invoice was found"));
        assertNotNull(PeriodCloseRules.reopenProblem("LOCKED", null));
        assertNotNull(PeriodCloseRules.reopenProblem("LOCKED", "too short"));
        assertNotNull(PeriodCloseRules.reopenProblem("LOCKED", "x".repeat(501)));
        assertNull(PeriodCloseRules.reopenProblem("LOCKED", "A late invoice was found"));
    }
}
