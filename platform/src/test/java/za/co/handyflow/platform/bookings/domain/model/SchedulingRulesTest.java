package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookings.domain.model.SchedulingRules.Span;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SchedulingRulesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 15);
    private static final LocalDateTime EARLY = LocalDateTime.of(2026, 12, 1, 8, 0);

    private static Span h(int fromH, int fromM, int toH, int toM) { return new Span(fromH * 60 + fromM, toH * 60 + toM); }

    private static List<Integer> starts(int duration, int before, int after, List<Span> shifts, List<Span> blocks, List<Span> busy, LocalDateTime now, int lead) {
        return SchedulingRules.freeStarts(DAY, duration, before, after, shifts, blocks, busy, now, lead, 365, 30);
    }

    // B1: the old engine looped forever when hours ended late in the evening

    @Test void hoursEndingAt2345DoNotHangAndStopBeforeMidnight() {
        List<Integer> s = starts(30, 0, 0, List.of(h(8, 0, 23, 45)), List.of(), List.of(), EARLY, 0);
        assertEquals(480, s.get(0));
        assertEquals(23 * 60, s.get(s.size() - 1)); // 23:00 + 30 = 23:30 fits; 23:30 + 30 = 24:00 is past 23:45
        assertTrue(s.size() < 100);
    }

    @Test void hoursEndingAtMidnightGiveSlotsToTheLastHalfHour() {
        Span shift = new Span(SchedulingRules.minutes(LocalTime.of(8, 0)), SchedulingRules.endMinutes(LocalTime.of(8, 0), LocalTime.MIDNIGHT));
        assertEquals(1440, shift.end());
        List<Integer> s = starts(30, 0, 0, List.of(shift), List.of(), List.of(), EARLY, 0);
        assertEquals(23 * 60 + 30, s.get(s.size() - 1)); // 23:30 to 24:00
    }

    @Test void twentyFourHourHoursWork() {
        List<Integer> s = starts(60, 0, 0, List.of(new Span(0, 1440)), List.of(), List.of(), EARLY, 0);
        assertEquals(0, s.get(0));
        assertEquals(23 * 60, s.get(s.size() - 1));
    }

    @Test void endMinutesTreatsMidnightAsEndOfDayOnlyAfterAStart() {
        assertEquals(1440, SchedulingRules.endMinutes(LocalTime.of(8, 0), LocalTime.MIDNIGHT));
        assertEquals(0, SchedulingRules.endMinutes(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT));
        assertEquals(1439, SchedulingRules.endMinutes(LocalTime.of(8, 0), LocalTime.of(23, 59)));
    }

    // Buffers, overlaps, blocks

    @Test void bufferKeepsNeighboursApart() {
        // An existing booking 10:00-10:30 with 15 minutes cleanup after it keeps 10:00-10:45.
        List<Span> busy = List.of(SchedulingRules.occupied(600, 30, 0, 15));
        List<Integer> s = starts(30, 0, 0, List.of(h(9, 0, 12, 0)), List.of(), busy, EARLY, 0);
        assertTrue(s.contains(9 * 60 + 30));   // 09:30-10:00 touches the booking only
        assertFalse(s.contains(10 * 60));
        assertFalse(s.contains(10 * 60 + 30)); // inside the cleanup time
        assertTrue(s.contains(11 * 60));
    }

    @Test void theNewBookingsOwnBufferBeforeAlsoCounts() {
        List<Span> busy = List.of(new Span(540, 570)); // 09:00-09:30, no buffers
        // New 30-minute service needing 20 minutes of set-up before: 09:30 would need 09:10 onwards, so it clashes.
        assertEquals("TAKEN", SchedulingRules.problem(DAY, 570, 30, 20, 0, List.of(h(9, 0, 12, 0)), List.of(), busy, EARLY, 0, 365));
        assertNull(SchedulingRules.problem(DAY, 600, 30, 20, 0, List.of(h(9, 0, 12, 0)), List.of(), busy, EARLY, 0, 365));
    }

    @Test void partialOverlapIsATaken() {
        List<Span> busy = List.of(new Span(540, 600)); // 09:00-10:00
        assertEquals("TAKEN", SchedulingRules.problem(DAY, 570, 60, 0, 0, List.of(h(8, 0, 17, 0)), List.of(), busy, EARLY, 0, 365)); // 09:30-10:30
        assertEquals("TAKEN", SchedulingRules.problem(DAY, 540, 45, 0, 0, List.of(h(8, 0, 17, 0)), List.of(), busy, EARLY, 0, 365)); // same start, shorter
        assertNull(SchedulingRules.problem(DAY, 600, 60, 0, 0, List.of(h(8, 0, 17, 0)), List.of(), busy, EARLY, 0, 365));              // back to back is fine
    }

    @Test void blocksAndFullDayBlocksRemoveSlots() {
        assertEquals("BLOCKED", SchedulingRules.problem(DAY, 720, 30, 0, 0, List.of(h(8, 0, 17, 0)), List.of(h(12, 0, 13, 0)), List.of(), EARLY, 0, 365));
        assertNull(SchedulingRules.problem(DAY, 780, 30, 0, 0, List.of(h(8, 0, 17, 0)), List.of(h(12, 0, 13, 0)), List.of(), EARLY, 0, 365));
        assertTrue(starts(30, 0, 0, List.of(h(8, 0, 17, 0)), List.of(SchedulingRules.FULL_DAY), List.of(), EARLY, 0).isEmpty());
    }

    @Test void outsideHoursAndNoShiftAreRefused() {
        assertEquals("OUTSIDE_HOURS", SchedulingRules.problem(DAY, 180, 30, 0, 0, List.of(h(8, 0, 17, 0)), List.of(), List.of(), EARLY, 0, 365)); // 03:00
        assertEquals("OUTSIDE_HOURS", SchedulingRules.problem(DAY, 16 * 60 + 45, 30, 0, 0, List.of(h(8, 0, 17, 0)), List.of(), List.of(), EARLY, 0, 365)); // ends 17:15
        assertEquals("OUTSIDE_HOURS", SchedulingRules.problem(DAY, 600, 30, 0, 0, List.of(), List.of(), List.of(), EARLY, 0, 365));
    }

    // B5: time, lead time and midnight

    @Test void aBookingCannotRunPastMidnight() {
        assertEquals("CROSSES_MIDNIGHT", SchedulingRules.problem(DAY, 22 * 60, 180, 0, 0, List.of(new Span(0, 1440)), List.of(), List.of(), EARLY, 0, 365));
        assertNull(SchedulingRules.problem(DAY, 22 * 60, 120, 0, 0, List.of(new Span(0, 1440)), List.of(), List.of(), EARLY, 0, 365));
    }

    @Test void leadTimeCountsAcrossMidnightNotJustToday() {
        // It is 21:00 on the 14th. A service needing 24 hours' notice cannot be booked for 07:00 on the 15th.
        LocalDateTime now = LocalDateTime.of(2026, 12, 14, 21, 0);
        assertEquals("TOO_SOON", SchedulingRules.problem(DAY, 7 * 60, 30, 0, 0, List.of(h(6, 0, 17, 0)), List.of(), List.of(), now, 24 * 60, 365));
        assertNull(SchedulingRules.problem(DAY, 21 * 60, 30, 0, 0, List.of(h(6, 0, 22, 0)), List.of(), List.of(), now, 24 * 60, 365));
    }

    @Test void leadTimeDoesNotWrapAtMidnightTheOldWay() {
        // 23:00 with 120 minutes lead: the old code made the cutoff 01:00 the same day, so nearly everything was allowed.
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 23, 0);
        assertEquals("PAST", SchedulingRules.problem(DAY, 22 * 60, 30, 0, 0, List.of(new Span(0, 1440)), List.of(), List.of(), now, 120, 365));
        assertEquals("TOO_SOON", SchedulingRules.problem(DAY, 23 * 60 + 30, 30, 0, 0, List.of(new Span(0, 1440)), List.of(), List.of(), now, 120, 365));
    }

    @Test void pastTimesAndTooFarAheadAreRefused() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 12, 0);
        assertEquals("PAST", SchedulingRules.problem(DAY, 9 * 60, 30, 0, 0, List.of(h(8, 0, 17, 0)), List.of(), List.of(), now, 0, 365));
        assertNull(SchedulingRules.problem(DAY, 13 * 60, 30, 0, 0, List.of(h(8, 0, 17, 0)), List.of(), List.of(), now, 0, 365));
        assertEquals("TOO_FAR", SchedulingRules.problem(DAY, 13 * 60, 30, 0, 0, List.of(h(8, 0, 17, 0)), List.of(), List.of(), now.minusDays(40), 0, 30));
    }

    @Test void badDurationsAreRefused() {
        assertEquals("BAD_DURATION", SchedulingRules.problem(DAY, 600, 0, 0, 0, List.of(h(8, 0, 17, 0)), List.of(), List.of(), EARLY, 0, 365));
        assertEquals("BAD_DURATION", SchedulingRules.problem(DAY, 0, 721, 0, 0, List.of(new Span(0, 1440)), List.of(), List.of(), EARLY, 0, 365));
    }

    // B3: staff hours replace business hours for that weekday, they do not delete them

    @Test void staffRowsOverrideBusinessRowsOnlyWhenTheyExist() {
        List<Span> business = List.of(h(9, 0, 17, 0));
        assertEquals(business, SchedulingRules.shiftsFor(List.of(), business));
        assertEquals(business, SchedulingRules.shiftsFor(null, business));
        assertEquals(List.of(h(10, 0, 14, 0)), SchedulingRules.shiftsFor(List.of(h(10, 0, 14, 0)), business));
        assertEquals(List.of(), SchedulingRules.shiftsFor(List.of(), List.of()));
    }

    // B9: what staff type in

    @Test void workingHoursAreChecked() {
        assertNull(SchedulingRules.hoursProblem(1, LocalTime.of(8, 0), LocalTime.of(17, 0)));
        assertNull(SchedulingRules.hoursProblem(0, LocalTime.of(0, 0), LocalTime.of(23, 59)));
        assertNull(SchedulingRules.hoursProblem(6, LocalTime.of(8, 0), LocalTime.MIDNIGHT)); // close at midnight
        assertEquals("HOURS_ORDER", SchedulingRules.hoursProblem(1, LocalTime.of(17, 0), LocalTime.of(8, 0)));
        assertEquals("HOURS_ORDER", SchedulingRules.hoursProblem(1, LocalTime.of(8, 0), LocalTime.of(8, 0)));
        assertEquals("BAD_DAY", SchedulingRules.hoursProblem(7, LocalTime.of(8, 0), LocalTime.of(9, 0)));
        assertEquals("BAD_DAY", SchedulingRules.hoursProblem(-1, LocalTime.of(8, 0), LocalTime.of(9, 0)));
        assertEquals("HOURS_MISSING", SchedulingRules.hoursProblem(1, null, LocalTime.of(9, 0)));
    }

    @Test void blocksAreWholeDaysOrHaveBothTimes() {
        assertNull(SchedulingRules.blockProblem(null, null));
        assertNull(SchedulingRules.blockProblem(LocalTime.of(12, 0), LocalTime.of(13, 0)));
        assertEquals("BLOCK_PARTIAL", SchedulingRules.blockProblem(LocalTime.of(12, 0), null));
        assertEquals("BLOCK_PARTIAL", SchedulingRules.blockProblem(null, LocalTime.of(13, 0)));
        assertEquals("BLOCK_ORDER", SchedulingRules.blockProblem(LocalTime.of(13, 0), LocalTime.of(12, 0)));
    }

    @Test void weekdayNumbersMatchTheSchema() {
        assertEquals(0, SchedulingRules.dayOfWeek(LocalDate.of(2026, 12, 13))); // Sunday
        assertEquals(1, SchedulingRules.dayOfWeek(LocalDate.of(2026, 12, 14))); // Monday
        assertEquals(6, SchedulingRules.dayOfWeek(LocalDate.of(2026, 12, 19))); // Saturday
    }

    @Test void everyCodeHasWords() {
        for (String c : new String[]{"BAD_DURATION", "CROSSES_MIDNIGHT", "PAST", "TOO_SOON", "TOO_FAR", "OUTSIDE_HOURS", "BLOCKED", "TAKEN", "BAD_DAY", "HOURS_MISSING", "HOURS_ORDER", "BLOCK_PARTIAL", "BLOCK_ORDER"}) {
            assertFalse("That is not possible.".equals(SchedulingRules.message(c)), c);
        }
    }
}
