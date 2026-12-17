package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TasksActivityRulesTest {
    private static final LocalDate D1 = LocalDate.of(2026, 12, 1), D2 = LocalDate.of(2026, 12, 2);
    private final UUID me = UUID.randomUUID(), other = UUID.randomUUID();

    @Test void aManagerMayChangeAnyEntry() { assertTrue(TasksActivityRules.mayChangeTimeEntry(true, me, other)); }
    @Test void someoneElseMayChangeOnlyTheirOwn() {
        assertTrue(TasksActivityRules.mayChangeTimeEntry(false, me, me));
        assertFalse(TasksActivityRules.mayChangeTimeEntry(false, me, other));
        assertFalse(TasksActivityRules.mayChangeTimeEntry(false, null, null));
        assertFalse(TasksActivityRules.mayChangeTimeEntry(false, me, null));
    }

    @Test void loggedLineShowsHoursDateAndNote() {
        assertEquals("2h on 2026-12-01 (site visit)", TasksActivityRules.timeLogged(new BigDecimal("2.00"), D1, "site visit"));
        assertEquals("1.5h on 2026-12-01", TasksActivityRules.timeLogged(new BigDecimal("1.50"), D1, "  "));
    }

    @Test void editedLineListsOnlyWhatChanged() {
        assertEquals("Entry by Sam: hours 2h to 3.5h",
                TasksActivityRules.timeEdited(new BigDecimal("2.00"), new BigDecimal("3.50"), D1, D1, "a", "a", "Sam"));
        assertEquals("Entry by Sam: date 2026-12-01 to 2026-12-02; note changed",
                TasksActivityRules.timeEdited(new BigDecimal("2"), new BigDecimal("2.00"), D1, D2, "a", "b", "Sam"));
        assertEquals("Entry by Sam: no change",
                TasksActivityRules.timeEdited(new BigDecimal("2"), new BigDecimal("2"), D1, D1, null, " ", "Sam"));
    }

    @Test void deletedLineKeepsWhatWasDeleted() {
        assertEquals("Entry by Sam: 4h on 2026-12-01 (paint)", TasksActivityRules.timeDeleted(new BigDecimal("4.00"), D1, "paint", "Sam"));
    }

    @Test void longNotesAreShortenedAndWholeLineIsCapped() {
        String line = TasksActivityRules.timeLogged(BigDecimal.ONE, D1, "x".repeat(300));
        assertTrue(line.contains("..."));
        assertTrue(line.length() < 120);
        assertTrue(TasksActivityRules.timeDeleted(BigDecimal.ONE, D1, "y", "n".repeat(900)).length() <= 600);
    }

    @Test void taskEventLines() {
        assertEquals("Fix gate", TasksActivityRules.created("Fix gate"));
        assertEquals("To do to Done", TasksActivityRules.moved("To do", "Done"));
        assertEquals("? to Done", TasksActivityRules.moved(null, "Done"));
        assertEquals("Sam Dube", TasksActivityRules.assigned("Sam Dube"));
        assertEquals("was Sam Dube", TasksActivityRules.unassigned("Sam Dube"));
        assertEquals("none to 2026-12-02", TasksActivityRules.dueChanged(null, D2));
        assertEquals("2026-12-01 to none", TasksActivityRules.dueChanged(D1, null));
        assertEquals("LOW to HIGH", TasksActivityRules.priorityChanged("LOW", "HIGH"));
        assertEquals("none to QUOTE", TasksActivityRules.linkChanged(null, "QUOTE"));
    }
}
