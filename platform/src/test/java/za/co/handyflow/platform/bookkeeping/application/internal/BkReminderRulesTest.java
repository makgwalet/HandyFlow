package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BkReminderRulesTest {
    private static final Instant NOW = Instant.parse("2026-12-09T09:15:00Z");
    private static Instant ago(int days) { return NOW.minus(Duration.ofDays(days)); }

    @Test void firstReminderComesAfterTheSetDays() {
        assertFalse(BkReminderRules.due("OPEN", ago(6), null, 0, NOW, 7));
        assertTrue(BkReminderRules.due("OPEN", ago(7), null, 0, NOW, 7));
        assertTrue(BkReminderRules.due("OPEN", ago(30), null, 0, NOW, 7));
    }
    @Test void laterRemindersCountFromTheLastOne() {
        assertFalse(BkReminderRules.due("OPEN", ago(30), ago(3), 1, NOW, 7));
        assertTrue(BkReminderRules.due("OPEN", ago(30), ago(7), 1, NOW, 7));
    }
    @Test void stopsAfterThreeReminders() {
        assertTrue(BkReminderRules.due("OPEN", ago(90), ago(10), 2, NOW, 7));
        assertFalse(BkReminderRules.due("OPEN", ago(90), ago(10), 3, NOW, 7));
    }
    @Test void onlyOpenRequestsAreReminded() {
        assertFalse(BkReminderRules.due("ANSWERED", ago(30), null, 0, NOW, 7));
        assertFalse(BkReminderRules.due("CLOSED", ago(30), null, 0, NOW, 7));
        assertFalse(BkReminderRules.due("OPEN", null, null, 0, NOW, 7));
    }
    @Test void daysMustBeInRange() {
        assertNull(BkReminderRules.daysProblem(2));
        assertNull(BkReminderRules.daysProblem(60));
        assertNotNull(BkReminderRules.daysProblem(1));
        assertNotNull(BkReminderRules.daysProblem(61));
    }
    @Test void titleAgreesWithTheCount() {
        assertTrue(BkReminderRules.title(1).endsWith("1 thing from you"));
        assertTrue(BkReminderRules.title(3).endsWith("3 things from you"));
    }
    @Test void messageListsAFewAndCountsTheRest() {
        String m = BkReminderRules.message(List.of("a", "b", "c", "d", "e", "f", "g"));
        assertTrue(m.contains("- a\n"));
        assertTrue(m.contains("- e\n"));
        assertFalse(m.contains("- f\n"));
        assertTrue(m.contains("and 2 more."));
        assertFalse(BkReminderRules.message(List.of("a")).contains("more."));
    }
    @Test void longQuestionsAreShortenedAndWhitespaceTidied() {
        String q = "Slip   for\nR250 " + "x".repeat(200);
        String s = BkReminderRules.shorten(q);
        assertTrue(s.length() <= BkReminderRules.LISTED_LENGTH);
        assertTrue(s.startsWith("Slip for R250 x"));
        assertTrue(s.endsWith("…"));
    }
}
