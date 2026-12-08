package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.TimeRules;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class TimeRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static BigDecimal b(String s) { return new BigDecimal(s); }

    @Test
    void aSensibleEntryIsAccepted() {
        assertNull(TimeRules.entryProblem(b("7.5"), TODAY, TODAY, "FIELDWORK", BigDecimal.ZERO));
        assertNull(TimeRules.entryProblem(b("0.25"), TODAY.minusDays(90), TODAY, "PLANNING", BigDecimal.ZERO));
    }

    @Test
    void badHoursAreRefused() {
        assertNotNull(TimeRules.entryProblem(null, TODAY, TODAY, "FIELDWORK", BigDecimal.ZERO));
        assertNotNull(TimeRules.entryProblem(BigDecimal.ZERO, TODAY, TODAY, "FIELDWORK", BigDecimal.ZERO));
        assertNotNull(TimeRules.entryProblem(b("-1"), TODAY, TODAY, "FIELDWORK", BigDecimal.ZERO));
        assertNotNull(TimeRules.entryProblem(b("1.3"), TODAY, TODAY, "FIELDWORK", BigDecimal.ZERO));
    }

    @Test
    void datesAndStatusAreChecked() {
        assertNotNull(TimeRules.entryProblem(b("1"), null, TODAY, "FIELDWORK", BigDecimal.ZERO));
        assertNotNull(TimeRules.entryProblem(b("1"), TODAY.plusDays(1), TODAY, "FIELDWORK", BigDecimal.ZERO));
        assertNotNull(TimeRules.entryProblem(b("1"), TODAY.minusDays(91), TODAY, "FIELDWORK", BigDecimal.ZERO));
        assertNotNull(TimeRules.entryProblem(b("1"), TODAY, TODAY, "CLOSED", BigDecimal.ZERO));
    }

    @Test
    void aDayCannotPassTwentyFourHours() {
        assertNull(TimeRules.entryProblem(b("8"), TODAY, TODAY, "FIELDWORK", b("16")));
        assertNotNull(TimeRules.entryProblem(b("8.25"), TODAY, TODAY, "FIELDWORK", b("16")));
    }

    @Test
    void onlyTheOwnerRemovesInsideTheWindowOnAnOpenEngagement() {
        assertNull(TimeRules.removeProblem(true, TODAY.minusDays(10), TODAY, "FIELDWORK"));
        assertNotNull(TimeRules.removeProblem(false, TODAY, TODAY, "FIELDWORK"));
        assertNotNull(TimeRules.removeProblem(true, TODAY, TODAY, "CLOSED"));
        assertNotNull(TimeRules.removeProblem(true, TODAY.minusDays(91), TODAY, "FIELDWORK"));
    }

    @Test
    void hoursBecomeDaysAtEightToTheDay() {
        assertEquals(b("1.5"), TimeRules.days(b("12")));
        assertEquals(b("0.0"), TimeRules.days(b("0.25")));
    }

    @Test
    void loadComparesPlannedDaysWithHoursWorked() {
        assertEquals(TimeRules.Load.NO_PLAN, TimeRules.load(BigDecimal.ZERO, BigDecimal.ZERO));
        assertEquals(TimeRules.Load.OVER, TimeRules.load(null, b("4")));
        assertEquals(TimeRules.Load.NOT_STARTED, TimeRules.load(b("5"), BigDecimal.ZERO));
        assertEquals(TimeRules.Load.WITHIN, TimeRules.load(b("5"), b("44")));
        assertEquals(TimeRules.Load.OVER, TimeRules.load(b("5"), b("44.25")));
    }
}
