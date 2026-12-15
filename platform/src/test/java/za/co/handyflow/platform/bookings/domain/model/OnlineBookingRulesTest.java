package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class OnlineBookingRulesTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 15, 10, 0);

    @Test void tokensAreLongRandomAndUrlSafe() {
        String a = OnlineBookingRules.newToken(), b = OnlineBookingRules.newToken();
        assertEquals(32, a.length());
        assertTrue(OnlineBookingRules.looksLikeToken(a));
        assertFalse(a.equals(b));
    }
    @Test void tokenShapeCheckRejectsJunk() {
        assertFalse(OnlineBookingRules.looksLikeToken(null));
        assertFalse(OnlineBookingRules.looksLikeToken("short"));
        assertFalse(OnlineBookingRules.looksLikeToken("../../etc/passwd/aaaaaaaaaaaaaaaaaaaaaaaa"));
        assertFalse(OnlineBookingRules.looksLikeToken("a'b" + "c".repeat(29)));
    }
    @Test void honeypotFilledMeansBot() {
        assertTrue(OnlineBookingRules.isBot("http://spam"));
        assertFalse(OnlineBookingRules.isBot(null));
        assertFalse(OnlineBookingRules.isBot("  "));
    }
    @Test void goodDetailsPass() {
        assertNull(OnlineBookingRules.problem("Thandi Mokoena", "Thandi@Example.com ", "082 555 0101", true));
        assertNull(OnlineBookingRules.problem("Thandi", "t@x.co.za", null, true));
    }
    @Test void badDetailsSayWhatToFix() {
        assertTrue(OnlineBookingRules.problem(" ", "a@b.co", null, true).contains("name"));
        assertTrue(OnlineBookingRules.problem("T", "not-an-email", null, true).contains("email"));
        assertTrue(OnlineBookingRules.problem("T", "a@b", null, true).contains("email"));
        assertTrue(OnlineBookingRules.problem("T", "a@b.co", "abc", true).contains("phone"));
        assertTrue(OnlineBookingRules.problem("T", "a@b.co", null, false).contains("tick"));
        assertTrue(OnlineBookingRules.problem("x".repeat(121), "a@b.co", null, true).contains("long"));
    }
    @Test void emailIsTidied() {
        assertEquals("a@b.co", OnlineBookingRules.cleanEmail("  A@B.co "));
        assertEquals("", OnlineBookingRules.cleanEmail(null));
    }
    @Test void textIsCleanedAndCapped() {
        assertNull(OnlineBookingRules.cleanText("   ", 10));
        assertEquals("abc", OnlineBookingRules.cleanText(" abc ", 10));
        assertEquals("abcde", OnlineBookingRules.cleanText("abcdefgh", 5));
        assertEquals("a b", OnlineBookingRules.cleanText("a\tb", 10));
    }
    @Test void cancelAllowedUntilCutoff() {
        assertTrue(OnlineBookingRules.canCancel("CONFIRMED", START, START.minusHours(25), 24));
        assertTrue(OnlineBookingRules.canCancel("PENDING", START, START.minusHours(24), 24));
        assertFalse(OnlineBookingRules.canCancel("CONFIRMED", START, START.minusHours(23), 24));
        assertTrue(OnlineBookingRules.canCancel("CONFIRMED", START, START.minusMinutes(1), 0));
        assertFalse(OnlineBookingRules.canCancel("CONFIRMED", START, START.plusMinutes(1), 0));
    }
    @Test void cancelNeverAllowedForFinishedBookings() {
        for (String s : new String[]{"CANCELLED", "COMPLETED", "NO_SHOW", "IN_PROGRESS"})
            assertFalse(OnlineBookingRules.canCancel(s, START, START.minusDays(5), 24));
    }
    @Test void cutoffSentenceReadsNaturally() {
        assertTrue(OnlineBookingRules.cutoffText(0).contains("any time"));
        assertTrue(OnlineBookingRules.cutoffText(24).contains("1 day before"));
        assertTrue(OnlineBookingRules.cutoffText(48).contains("2 days before"));
        assertTrue(OnlineBookingRules.cutoffText(5).contains("5 hours before"));
        assertTrue(OnlineBookingRules.cutoffText(1).contains("1 hour before"));
    }

    @Test void hiddenOrInactiveServicesAreNotOffered() {
        assertTrue(OnlineBookingRules.offeredOnline(true, true));
        assertFalse(OnlineBookingRules.offeredOnline(true, false));
        assertFalse(OnlineBookingRules.offeredOnline(false, true));
        assertFalse(OnlineBookingRules.offeredOnline(false, false));
    }
}
