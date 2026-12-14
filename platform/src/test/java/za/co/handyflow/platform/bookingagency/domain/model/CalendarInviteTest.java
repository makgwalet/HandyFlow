package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalendarInviteTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 13, 20, 0);

    private String ics(boolean cancelled, int seq) {
        return CalendarInvite.build("abc", "Haircut at Glow Salon", "12 Main Rd, Sandton", "With Nomsa; bring a photo, thanks",
                LocalDateTime.of(2026, 12, 14, 10, 0), LocalDateTime.of(2026, 12, 14, 10, 30), "Africa/Johannesburg", cancelled, seq, NOW);
    }

    @Test void startsAreSentAsUtcBecauseSouthAfricaIsTwoHoursAhead() {
        String s = ics(false, 0);
        assertTrue(s.contains("DTSTART:20261214T080000Z\r\n"));
        assertTrue(s.contains("DTEND:20261214T083000Z\r\n"));
    }

    @Test void sameBookingSameUidSoAChangeReplacesTheOldEntry() {
        assertTrue(ics(false, 0).contains("UID:abc@handyflow\r\n"));
        assertTrue(ics(false, 2).contains("SEQUENCE:2\r\n"));
    }

    @Test void cancelUsesCancelMethodAndStatus() {
        String s = ics(true, 1);
        assertTrue(s.contains("METHOD:CANCEL\r\n"));
        assertTrue(s.contains("STATUS:CANCELLED\r\n"));
        assertFalse(s.contains("STATUS:CONFIRMED"));
    }

    @Test void commasAndSemicolonsInTextAreEscaped() {
        String s = ics(false, 0);
        assertTrue(s.contains("LOCATION:12 Main Rd\\, Sandton"));
        assertTrue(s.contains("DESCRIPTION:With Nomsa\\; bring a photo\\, thanks"));
    }

    @Test void longLinesAreFoldedAt75BytesAndEveryLineEndsInCrLf() {
        String long1 = "x".repeat(200);
        String s = CalendarInvite.build("u", long1, null, null, NOW, NOW.plusHours(1), "bad/zone", false, 0, NOW);
        for (String l : s.split("\r\n")) assertTrue(l.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 75, l);
        assertTrue(s.endsWith("END:VCALENDAR\r\n"));
        assertEquals(-1, s.replace("\r\n", "").indexOf("\n"));
    }

    @Test void anUnknownZoneFallsBackToJohannesburg() {
        String s = CalendarInvite.build("u", "x", null, null, LocalDateTime.of(2026, 12, 14, 10, 0), LocalDateTime.of(2026, 12, 14, 11, 0), "Nowhere/Land", false, 0, NOW);
        assertTrue(s.contains("DTSTART:20261214T080000Z"));
    }
}
