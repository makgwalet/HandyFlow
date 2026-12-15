package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-14T08:00:00Z");

    @Test void aGoodMessageHasNoProblem() {
        assertNull(MessageRules.problem("Thandi Mokoena", "082 555 1234", null, "Please call me back about the quote."));
        assertNull(MessageRules.problem("Thandi", null, "thandi@example.com", "Call me."));
    }
    @Test void needsNameWayToReachAndText() {
        assertTrue(MessageRules.problem(" ", "0825551234", null, "Hi").contains("name"));
        assertTrue(MessageRules.problem("Thandi", null, null, "Hi").contains("phone number or an email"));
        assertTrue(MessageRules.problem("Thandi", "  ", " ", "Hi").contains("phone number or an email"));
        assertTrue(MessageRules.problem("Thandi", "0825551234", null, "  ").contains("Write the message"));
    }
    @Test void checksPhoneEmailAndLength() {
        assertTrue(MessageRules.problem("Thandi", "12345", null, "Hi").contains("too short"));
        assertTrue(MessageRules.problem("Thandi", null, "not-an-email", "Hi").contains("email"));
        assertTrue(MessageRules.problem("Thandi", "0825551234", null, "x".repeat(MessageRules.MAX_BODY + 1)).contains("too long"));
        assertNull(MessageRules.problem("Thandi", "0825551234", null, "x".repeat(MessageRules.MAX_BODY)));
    }
    @Test void urgencyDefaultsToNormal() {
        assertEquals("URGENT", MessageRules.urgency(" urgent "));
        assertEquals("NORMAL", MessageRules.urgency(null));
        assertEquals("NORMAL", MessageRules.urgency("whenever"));
    }
    @Test void urgentIsNudgedEveryHourUpToThreeTimes() {
        assertFalse(MessageRules.nudgeDue("NEW", "URGENT", 0, NOW.minusSeconds(30 * 60), null, NOW));
        assertTrue(MessageRules.nudgeDue("NEW", "URGENT", 0, NOW.minusSeconds(61 * 60), null, NOW));
        assertFalse(MessageRules.nudgeDue("NEW", "URGENT", 1, NOW.minusSeconds(5 * 3600), NOW.minusSeconds(20 * 60), NOW));
        assertTrue(MessageRules.nudgeDue("NEW", "URGENT", 2, NOW.minusSeconds(5 * 3600), NOW.minusSeconds(61 * 60), NOW));
        assertFalse(MessageRules.nudgeDue("NEW", "URGENT", 3, NOW.minusSeconds(9 * 3600), NOW.minusSeconds(2 * 3600), NOW));
    }
    @Test void normalIsNudgedAfterADayUpToTwice() {
        assertFalse(MessageRules.nudgeDue("NEW", "NORMAL", 0, NOW.minusSeconds(23 * 3600), null, NOW));
        assertTrue(MessageRules.nudgeDue("NEW", "NORMAL", 0, NOW.minusSeconds(25 * 3600), null, NOW));
        assertFalse(MessageRules.nudgeDue("NEW", "NORMAL", 1, NOW.minusSeconds(60 * 3600), NOW.minusSeconds(10 * 3600), NOW));
        assertTrue(MessageRules.nudgeDue("NEW", "NORMAL", 1, NOW.minusSeconds(60 * 3600), NOW.minusSeconds(25 * 3600), NOW));
        assertFalse(MessageRules.nudgeDue("NEW", "NORMAL", 2, NOW.minusSeconds(200 * 3600), NOW.minusSeconds(100 * 3600), NOW));
    }
    @Test void readOrClosedIsNeverNudged() {
        assertFalse(MessageRules.nudgeDue("READ", "URGENT", 0, NOW.minusSeconds(9 * 3600), null, NOW));
        assertFalse(MessageRules.nudgeDue("CLOSED", "URGENT", 0, NOW.minusSeconds(9 * 3600), null, NOW));
        assertFalse(MessageRules.nudgeDue("NEW", "URGENT", 0, null, null, NOW));
    }
    @Test void closingAndReading() {
        assertTrue(MessageRules.canClose("NEW"));
        assertTrue(MessageRules.canClose("READ"));
        assertFalse(MessageRules.canClose("CLOSED"));
        assertTrue(MessageRules.canMarkRead("NEW"));
        assertFalse(MessageRules.canMarkRead("READ"));
        assertFalse(MessageRules.canMarkRead("CLOSED"));
    }
    @Test void emailNamesTheCallerAndKeepsTheText() {
        var m = AgencyEmailText.message("Front Desk Co", "Glow Salon", "Lerato Dube", "Thandi <b>", "0825551234", "t@x.co", "Call me\nplease & thanks", true,
                LocalDateTime.of(2026, 12, 14, 10, 0), 0);
        assertTrue(m.subject().startsWith("URGENT: Message from Thandi"), m.subject());
        assertTrue(m.text().contains("0825551234") && m.text().contains("please & thanks"), "plain text keeps the message");
        assertTrue(m.html().contains("Thandi &lt;b&gt;") && m.html().contains("please &amp; thanks"), "html is escaped");
        assertFalse(m.html().contains("Thandi <b>"), "caller name cannot inject html");
        var n = AgencyEmailText.message("Front Desk Co", "Glow Salon", null, "Thandi", null, "t@x.co", "Hi", false, LocalDateTime.of(2026, 12, 14, 10, 0), 1);
        assertTrue(n.subject().startsWith("Reminder: Message from Thandi"), n.subject());
        assertTrue(n.text().startsWith("Hi Glow Salon,"), n.text());
        assertFalse(n.text().contains("Phone:"), "no phone line when none given");
    }
}
