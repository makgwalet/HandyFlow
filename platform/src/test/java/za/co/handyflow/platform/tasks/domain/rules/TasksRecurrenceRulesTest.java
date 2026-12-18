package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class TasksRecurrenceRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);

    @Test void noSettingMeansDoesNotRepeat() {
        assertNull(TasksRecurrenceRules.problem(null, null));
        assertNull(TasksRecurrenceRules.nextDue(TODAY, null, null, TODAY));
    }

    @Test void bothPartsAreNeededAndMustBeSensible() {
        assertNotNull(TasksRecurrenceRules.problem("WEEK", null));
        assertNotNull(TasksRecurrenceRules.problem(null, 2));
        assertNotNull(TasksRecurrenceRules.problem("YEAR", 1));
        assertNotNull(TasksRecurrenceRules.problem("DAY", 0));
        assertNotNull(TasksRecurrenceRules.problem("DAY", 100));
        assertNull(TasksRecurrenceRules.problem("DAY", 99));
        assertNull(TasksRecurrenceRules.problem("MONTH", 1));
    }

    @Test void noDueDateMeansNoNextCopy() {
        assertNull(TasksRecurrenceRules.nextDue(null, "DAY", 1, TODAY));
    }

    @Test void onTimeCompletionGivesTheNextDateInTheSeries() {
        assertEquals(LocalDate.of(2026, 12, 25), TasksRecurrenceRules.nextDue(LocalDate.of(2026, 12, 18), "WEEK", 1, TODAY));
        assertEquals(LocalDate.of(2026, 12, 20), TasksRecurrenceRules.nextDue(LocalDate.of(2026, 12, 18), "DAY", 2, TODAY));
        assertEquals(LocalDate.of(2027, 1, 18), TasksRecurrenceRules.nextDue(LocalDate.of(2026, 12, 18), "MONTH", 1, TODAY));
    }

    @Test void aLateCompletionSkipsToTheFirstDateAfterToday() {
        // weekly from 20 Nov: 27 Nov, 4 Dec, 11 Dec, 18 Dec (today, not after), 25 Dec
        assertEquals(LocalDate.of(2026, 12, 25), TasksRecurrenceRules.nextDue(LocalDate.of(2026, 11, 20), "WEEK", 1, TODAY));
        // a task due today repeating daily is next due tomorrow, never today
        assertEquals(TODAY.plusDays(1), TasksRecurrenceRules.nextDue(TODAY, "DAY", 1, TODAY));
    }

    @Test void aMonthEndStaysAtTheMonthEndWithoutDrifting() {
        LocalDate jan31 = LocalDate.of(2026, 1, 31);
        assertEquals(LocalDate.of(2026, 2, 28), TasksRecurrenceRules.nextDue(jan31, "MONTH", 1, LocalDate.of(2026, 1, 31)));
        assertEquals(LocalDate.of(2026, 3, 31), TasksRecurrenceRules.nextDue(jan31, "MONTH", 1, LocalDate.of(2026, 2, 28)));
    }

    @Test void labelsReadNaturally() {
        assertEquals("every week", TasksRecurrenceRules.label("WEEK", 1));
        assertEquals("every 3 months", TasksRecurrenceRules.label("MONTH", 3));
        assertEquals("", TasksRecurrenceRules.label(null, null));
    }
}
