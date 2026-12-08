package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReminderRulesTest {
    @Test void thirtyDayWindow() {
        assertEquals(30, ReminderRules.decide(30, false, false, false).window());
        assertEquals(30, ReminderRules.decide(10, false, false, false).window());
        assertEquals(0, ReminderRules.decide(10, true, false, false).window());
    }
    @Test void missedDaysCatchUp() {
        var d = ReminderRules.decide(5, false, false, false);
        assertEquals(7, d.window());
        assertTrue(d.mark30()); assertTrue(d.mark7()); assertFalse(d.mark1());
    }
    @Test void oneDayMarksAll() {
        var d = ReminderRules.decide(1, false, false, false);
        assertEquals(1, d.window());
        assertTrue(d.mark30() && d.mark7() && d.mark1());
        assertEquals(0, ReminderRules.decide(1, true, true, true).window());
    }
    @Test void noOlderWindowAfterNewer() {
        assertEquals(0, ReminderRules.decide(1, false, false, true).window());
        assertEquals(0, ReminderRules.decide(6, false, true, false).window());
    }
    @Test void outOfRange() {
        assertEquals(0, ReminderRules.decide(-1, false, false, false).window());
        assertEquals(0, ReminderRules.decide(31, false, false, false).window());
        assertTrue(ReminderRules.decide(0, false, false, false).send());
    }
    @Test void quietStages() {
        assertTrue(ReminderRules.quietStage("PAUSED"));
        assertTrue(ReminderRules.quietStage("CLOSED"));
        assertFalse(ReminderRules.quietStage("ACTIVE"));
        assertFalse(ReminderRules.quietStage(null));
    }
}
