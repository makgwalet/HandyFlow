package za.co.handyflow.platform.projects.application.internal.change;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.application.internal.schedule.SimpleWorkingCalendar;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** An approved delay is counted in working days, the way the scheduler counts, not in calendar days. */
class WorkingDayShiftTest {

    static final SimpleWorkingCalendar WEEKDAYS = SimpleWorkingCalendar.weekdays();

    @Test void fiveWorkingDaysFromAFridayIsTheNextFriday() {
        LocalDate fri = LocalDate.of(2026, 12, 11);
        assertEquals(DayOfWeek.FRIDAY, fri.getDayOfWeek());
        assertEquals(LocalDate.of(2026, 12, 18), WEEKDAYS.shiftWorkingDays(fri, 5));
    }

    @Test void weekendsAreSkippedGoingForwardAndBack() {
        LocalDate mon = LocalDate.of(2026, 12, 14);
        assertEquals(LocalDate.of(2026, 12, 11), WEEKDAYS.shiftWorkingDays(mon, -1));   // back over the weekend
        assertEquals(LocalDate.of(2026, 12, 15), WEEKDAYS.shiftWorkingDays(mon, 1));
        assertEquals(mon, WEEKDAYS.shiftWorkingDays(mon, 0));
    }

    @Test void aWeekendEndMovesFromTheLastWorkingDay() {
        LocalDate sat = LocalDate.of(2026, 12, 12);
        assertEquals(LocalDate.of(2026, 12, 14), WEEKDAYS.shiftWorkingDays(sat, 1));   // Fri + 1 = Mon
    }

    @Test void holidaysAreSkipped() {
        SimpleWorkingCalendar cal = new SimpleWorkingCalendar(
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
                Set.of(LocalDate.of(2026, 12, 16)));   // Reconciliation Day
        assertEquals(LocalDate.of(2026, 12, 17), cal.shiftWorkingDays(LocalDate.of(2026, 12, 15), 1));
    }

    @Test void endAndBaselineMoveByTheSameWorkingDays() {
        ChangeEffectEngine.ScheduleShift s = ChangeEffectEngine.shiftEndWorking(
                LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 11), LocalDate.of(2026, 6, 1), 3, WEEKDAYS);
        assertEquals(LocalDate.of(2026, 12, 23), s.newEnd());
        assertEquals(LocalDate.of(2026, 12, 16), s.newBaselineEnd());
    }

    @Test void recoveryCannotPutTheEndBeforeTheStart() {
        assertThrows(IllegalArgumentException.class, () -> ChangeEffectEngine.shiftEndWorking(
                LocalDate.of(2026, 6, 10), null, LocalDate.of(2026, 6, 8), -5, WEEKDAYS));
    }
}
