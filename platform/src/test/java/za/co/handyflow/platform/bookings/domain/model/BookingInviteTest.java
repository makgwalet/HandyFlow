package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingInviteTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 15, 9, 0);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 8, 0);

    @Test void timesAreCarriedAsUtcFromTheBusinessZone() {
        String ics = BookingInvite.build("abc", "Haircut", "Sandton", "Booking BK1", START, START.plusHours(1), "Africa/Johannesburg", false, 3, NOW);
        assertTrue(ics.contains("DTSTART:20261215T070000Z\r\n"));
        assertTrue(ics.contains("DTEND:20261215T080000Z\r\n"));
        assertTrue(ics.contains("UID:abc@handyflow-bookings\r\n"));
        assertTrue(ics.contains("SEQUENCE:3\r\n"));
        assertTrue(ics.contains("METHOD:PUBLISH\r\n"));
        assertTrue(ics.contains("STATUS:CONFIRMED\r\n"));
    }
    @Test void aCancellationReplacesTheEarlierEntry() {
        String ics = BookingInvite.build("abc", "Haircut", null, null, START, START.plusHours(1), "Africa/Johannesburg", true, 4, NOW);
        assertTrue(ics.contains("METHOD:CANCEL\r\n"));
        assertTrue(ics.contains("STATUS:CANCELLED\r\n"));
        assertFalse(ics.contains("LOCATION"));
    }
    @Test void specialCharactersAreEscapedAndLongLinesFolded() {
        String ics = BookingInvite.build("abc", "Cut, colour; wash", "x".repeat(200), null, START, START.plusHours(1), "nonsense", false, 0, NOW);
        assertTrue(ics.contains("SUMMARY:Cut\\, colour\\; wash\r\n"));
        assertTrue(ics.contains("\r\n x"));
        assertTrue(ics.contains("DTSTART:20261215T070000Z"));
    }
    @Test void theSequenceGoesUpWithEveryLaterChange() {
        int a = BookingInvite.sequenceFor(Instant.parse("2026-12-14T08:00:00Z"));
        int b = BookingInvite.sequenceFor(Instant.parse("2026-12-14T08:01:00Z"));
        assertTrue(b > a);
        assertEquals(0, BookingInvite.sequenceFor(null));
        assertTrue(a > 0);
    }
}
