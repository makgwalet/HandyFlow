package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingReminderRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-14T08:00:00Z");
    private static final LocalDateTime LOCAL_NOW = LocalDateTime.of(2026, 12, 14, 10, 0);
    private static final Instant MADE_LONG_AGO = NOW.minusSeconds(48 * 3600);

    @Test void dueInsideTheLast24Hours() {
        assertTrue(BookingReminderRules.due("CONFIRMED", "a@b.co", false, LOCAL_NOW.plusHours(20), LOCAL_NOW, MADE_LONG_AGO, NOW));
    }
    @Test void waitingBookingsAreRemindedToo() {
        assertTrue(BookingReminderRules.due("PENDING", "a@b.co", false, LOCAL_NOW.plusHours(20), LOCAL_NOW, MADE_LONG_AGO, NOW));
    }
    @Test void notForDeadOrFinishedBookings() {
        for (String s : new String[]{"CANCELLED", "NO_SHOW", "COMPLETED", "IN_PROGRESS"})
            assertFalse(BookingReminderRules.due(s, "a@b.co", false, LOCAL_NOW.plusHours(20), LOCAL_NOW, MADE_LONG_AGO, NOW));
    }
    @Test void notTooEarlyAndNotTooLate() {
        assertFalse(BookingReminderRules.due("CONFIRMED", "a@b.co", false, LOCAL_NOW.plusHours(25), LOCAL_NOW, MADE_LONG_AGO, NOW));
        assertFalse(BookingReminderRules.due("CONFIRMED", "a@b.co", false, LOCAL_NOW.plusMinutes(30), LOCAL_NOW, MADE_LONG_AGO, NOW));
        assertFalse(BookingReminderRules.due("CONFIRMED", "a@b.co", false, LOCAL_NOW.minusHours(1), LOCAL_NOW, MADE_LONG_AGO, NOW));
    }
    @Test void aBookingMadeAMomentAgoIsNotRemindedYet() {
        assertFalse(BookingReminderRules.due("CONFIRMED", "a@b.co", false, LOCAL_NOW.plusHours(20), LOCAL_NOW, NOW.minusSeconds(3600), NOW));
        assertTrue(BookingReminderRules.due("CONFIRMED", "a@b.co", false, LOCAL_NOW.plusHours(20), LOCAL_NOW, NOW.minusSeconds(13 * 3600), NOW));
    }
    @Test void onceOnlyAndOnlyWithAnAddress() {
        assertFalse(BookingReminderRules.due("CONFIRMED", "a@b.co", true, LOCAL_NOW.plusHours(20), LOCAL_NOW, MADE_LONG_AGO, NOW));
        assertFalse(BookingReminderRules.due("CONFIRMED", " ", false, LOCAL_NOW.plusHours(20), LOCAL_NOW, MADE_LONG_AGO, NOW));
        assertFalse(BookingReminderRules.due("CONFIRMED", null, false, LOCAL_NOW.plusHours(20), LOCAL_NOW, MADE_LONG_AGO, NOW));
    }
}
