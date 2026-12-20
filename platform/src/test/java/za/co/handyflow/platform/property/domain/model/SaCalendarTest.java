package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SaCalendarTest {
    private final SaCalendar cal = SaCalendar.standard();

    @Test
    void easter_and_the_holidays_that_follow_it() {
        assertEquals(LocalDate.of(2027, 3, 28), SaCalendar.easter(2027));
        assertEquals(LocalDate.of(2026, 4, 5), SaCalendar.easter(2026));
        assertEquals(LocalDate.of(2028, 4, 16), SaCalendar.easter(2028));
        assertTrue(cal.isHoliday(LocalDate.of(2027, 3, 26)));   // Good Friday
        assertTrue(cal.isHoliday(LocalDate.of(2027, 3, 29)));   // Family Day
        assertFalse(cal.isHoliday(LocalDate.of(2027, 3, 30)));
    }

    @Test
    void a_holiday_on_a_sunday_moves_to_the_monday_but_one_on_a_saturday_does_not() {
        assertTrue(cal.isHoliday(LocalDate.of(2027, 3, 21)));   // Sunday
        assertTrue(cal.isHoliday(LocalDate.of(2027, 3, 22)));   // the Monday
        assertTrue(cal.isHoliday(LocalDate.of(2027, 12, 27)));  // Boxing Day on a Sunday
        assertTrue(cal.isHoliday(LocalDate.of(2027, 12, 25)));  // Saturday: itself only
        assertFalse(cal.isHoliday(LocalDate.of(2027, 12, 24)));
        assertTrue(cal.isHoliday(LocalDate.of(2028, 1, 1)));
    }

    @Test
    void weekends_and_holidays_are_not_business_days() {
        assertFalse(cal.isBusinessDay(LocalDate.of(2026, 12, 19)));   // Saturday
        assertFalse(cal.isBusinessDay(LocalDate.of(2026, 12, 25)));
        assertTrue(cal.isBusinessDay(LocalDate.of(2026, 12, 18)));
        assertFalse(cal.isBusinessDay(LocalDate.of(2026, 12, 16)));   // Day of Reconciliation
    }

    @Test
    void counting_skips_easter_and_can_skip_the_festive_break() {
        assertEquals(LocalDate.of(2027, 4, 21), cal.plus(LocalDate.of(2027, 3, 22), 20));
        assertEquals(LocalDate.of(2027, 1, 14), cal.plus(LocalDate.of(2026, 12, 14), 20));
        assertEquals(LocalDate.of(2027, 1, 28), cal.withFestiveClosure().plus(LocalDate.of(2026, 12, 14), 20));
        assertEquals(13, cal.between(LocalDate.of(2026, 12, 19), LocalDate.of(2027, 1, 8)));
    }

    @Test
    void a_one_off_holiday_from_the_platform_table_counts_too() {
        LocalDate election = LocalDate.of(2027, 5, 5);
        assertTrue(cal.isBusinessDay(election));
        assertFalse(cal.withExtraHolidays(Set.of(election)).isBusinessDay(election));
    }
}
