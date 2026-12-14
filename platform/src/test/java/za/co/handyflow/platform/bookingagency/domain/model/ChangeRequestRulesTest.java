package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class ChangeRequestRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 9, 0);
    private static final LocalDateTime LATER = NOW.plusDays(1);

    @Test void aConfirmedFutureBookingCanBeAskedToCancelWithoutAMessage() {
        assertNull(ChangeRequestRules.problem("CONFIRMED", LATER, NOW, null, "CANCEL", null));
        assertNull(ChangeRequestRules.problem("CONFIRMED", LATER, NOW, null, "CANCEL", "   "));
    }

    @Test void movingNeedsAWishForTheNewTime() {
        assertEquals("NOTE_REQUIRED", ChangeRequestRules.problem("CONFIRMED", LATER, NOW, null, "RESCHEDULE", " "));
        assertNull(ChangeRequestRules.problem("CONFIRMED", LATER, NOW, null, "RESCHEDULE", "Friday afternoon"));
    }

    @Test void onlyConfirmedFutureBookingsWithNoOpenRequest() {
        assertEquals("NOT_CONFIRMED", ChangeRequestRules.problem("PENDING", LATER, NOW, null, "CANCEL", null));
        assertEquals("NOT_CONFIRMED", ChangeRequestRules.problem("CANCELLED", LATER, NOW, null, "CANCEL", null));
        assertEquals("BOOKING_PAST", ChangeRequestRules.problem("CONFIRMED", NOW, NOW, null, "CANCEL", null));
        assertEquals("BOOKING_PAST", ChangeRequestRules.problem("CONFIRMED", NOW.minusHours(1), NOW, null, "CANCEL", null));
        assertEquals("ALREADY_REQUESTED", ChangeRequestRules.problem("CONFIRMED", LATER, NOW, "CANCEL", "RESCHEDULE", "x"));
    }

    @Test void badTypeAndLongNotesAreRefused() {
        assertEquals("BAD_TYPE", ChangeRequestRules.problem("CONFIRMED", LATER, NOW, null, "DELETE", null));
        assertEquals("BAD_TYPE", ChangeRequestRules.problem("CONFIRMED", LATER, NOW, null, null, null));
        assertEquals("NOTE_TOO_LONG", ChangeRequestRules.problem("CONFIRMED", LATER, NOW, null, "CANCEL", "x".repeat(401)));
        assertNull(ChangeRequestRules.problem("CONFIRMED", LATER, NOW, null, "CANCEL", "x".repeat(400)));
    }

    @Test void everyProblemHasWordsAndNotesAreCleaned() {
        for (String c : new String[]{"BAD_TYPE", "NOT_CONFIRMED", "BOOKING_PAST", "ALREADY_REQUESTED", "NOTE_TOO_LONG", "NOTE_REQUIRED"}) {
            assertFalse("That cannot be done.".equals(ChangeRequestRules.message(c)));
        }
        assertNull(ChangeRequestRules.clean("  "));
        assertNull(ChangeRequestRules.clean(null));
        assertEquals("Friday", ChangeRequestRules.clean(" Friday "));
    }
}
