package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.SchedulingRules.Day;
import za.co.handyflow.platform.bookingagency.domain.model.SchedulingRules.Span;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SchedulingRulesTest {
    private final Day day = new Day(LocalTime.of(9, 0), LocalTime.of(17, 0), LocalTime.of(12, 0), LocalTime.of(13, 0));
    private final LocalDate tue = LocalDate.of(2026, 12, 15);
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 13, 10, 0);

    private LocalDateTime at(int h, int m) { return tue.atTime(h, m); }

    @Test
    void a_booking_inside_the_hours_fits() {
        assertNull(SchedulingRules.problem(day, null, at(10, 0), at(10, 45), now));
    }

    @Test
    void outside_hours_break_closed_and_past_are_refused() {
        assertEquals(SchedulingRules.OUTSIDE_HOURS, SchedulingRules.problem(day, null, at(3, 0), at(3, 45), now));
        assertEquals(SchedulingRules.OUTSIDE_HOURS, SchedulingRules.problem(day, null, at(16, 30), at(17, 15), now));
        assertEquals(SchedulingRules.DURING_BREAK, SchedulingRules.problem(day, null, at(11, 30), at(12, 15), now));
        assertEquals(SchedulingRules.CLOSED, SchedulingRules.problem(day, "Public holiday", at(10, 0), at(10, 30), now));
        assertEquals(SchedulingRules.NOT_WORKING_DAY, SchedulingRules.problem(null, null, at(10, 0), at(10, 30), now));
        assertEquals(SchedulingRules.IN_THE_PAST, SchedulingRules.problem(day, null, now.minusHours(2), now.minusHours(1), now));
    }

    @Test
    void a_booking_may_start_a_few_minutes_ago_but_not_an_hour() {
        LocalDateTime today = LocalDateTime.of(2026, 12, 13, 10, 0);
        assertNull(SchedulingRules.problem(day, null, today.minusMinutes(4), today.plusMinutes(26), today));
        assertEquals(SchedulingRules.IN_THE_PAST, SchedulingRules.problem(day, null, today.minusMinutes(60), today.minusMinutes(30), today));
    }

    @Test
    void a_booking_that_runs_past_midnight_is_refused() {
        assertEquals(SchedulingRules.OUTSIDE_HOURS, SchedulingRules.problem(day, null, at(16, 0), tue.plusDays(1).atTime(0, 30), now));
    }

    @Test
    void the_buffer_blocks_the_next_slot_but_touching_is_fine() {
        // 60 minute service + 15 minute buffer from 09:00 blocks until 10:15
        Span taken = new Span(at(9, 0), SchedulingRules.blockedUntil(at(10, 0), 15));
        List<LocalTime> starts = SchedulingRules.freeStarts(day, null, tue, 60, 0, List.of(taken), now, 30);
        assertFalse(starts.contains(LocalTime.of(10, 0)));
        assertTrue(starts.contains(LocalTime.of(10, 30)));
        assertTrue(SchedulingRules.clash(at(9, 0), at(10, 0), at(9, 30), at(10, 30)));
        assertFalse(SchedulingRules.clash(at(9, 0), at(10, 0), at(10, 0), at(11, 0)));
    }

    @Test
    void free_starts_skip_the_break_and_the_end_of_the_day() {
        List<LocalTime> starts = SchedulingRules.freeStarts(day, null, tue, 60, 0, List.of(), now, 60);
        assertEquals(List.of(LocalTime.of(9, 0), LocalTime.of(10, 0), LocalTime.of(11, 0), LocalTime.of(13, 0), LocalTime.of(14, 0), LocalTime.of(15, 0), LocalTime.of(16, 0)), starts);
    }

    @Test
    void a_closed_day_has_no_slots() {
        assertTrue(SchedulingRules.freeStarts(day, "Holiday", tue, 30, 0, List.of(), now, 30).isEmpty());
        assertTrue(SchedulingRules.freeStarts(null, null, tue, 30, 0, List.of(), now, 30).isEmpty());
    }

    @Test
    void the_buffer_of_the_new_booking_counts_too() {
        // someone is booked from 10:00; a 60 minute service with a 30 minute buffer cannot start at 09:00 (blocked until 10:30)
        Span taken = new Span(at(10, 0), at(11, 0));
        List<LocalTime> starts = SchedulingRules.freeStarts(day, null, tue, 60, 30, List.of(taken), now, 30);
        assertFalse(starts.contains(LocalTime.of(9, 0)));
        assertFalse(starts.contains(LocalTime.of(9, 30)));
        assertTrue(starts.contains(LocalTime.of(11, 0)));
    }
}
