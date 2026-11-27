package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

class NotificationRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 27);

    @Test void tooEarlyGivesNothing() { assertNull(NotificationRules.threshold(TODAY, TODAY.plusDays(8), NotificationRules.DEADLINE_DAYS)); }
    @Test void sevenDaysOutIsTheFirstThreshold() { assertEquals(Integer.valueOf(7), NotificationRules.threshold(TODAY, TODAY.plusDays(7), NotificationRules.DEADLINE_DAYS)); }
    @Test void betweenThresholdsUsesTheNextOneDown() {
        assertEquals(Integer.valueOf(7), NotificationRules.threshold(TODAY, TODAY.plusDays(5), NotificationRules.DEADLINE_DAYS));
        assertEquals(Integer.valueOf(3), NotificationRules.threshold(TODAY, TODAY.plusDays(3), NotificationRules.DEADLINE_DAYS));
        assertEquals(Integer.valueOf(3), NotificationRules.threshold(TODAY, TODAY.plusDays(2), NotificationRules.DEADLINE_DAYS));
    }
    @Test void dueTodayAndTomorrowUseTheLastThreshold() {
        assertEquals(Integer.valueOf(1), NotificationRules.threshold(TODAY, TODAY, NotificationRules.DEADLINE_DAYS));
        assertEquals(Integer.valueOf(1), NotificationRules.threshold(TODAY, TODAY.plusDays(1), NotificationRules.DEADLINE_DAYS));
    }
    @Test void pastDatesAndMissingDatesGiveNothing() {
        assertNull(NotificationRules.threshold(TODAY, TODAY.minusDays(1), NotificationRules.DEADLINE_DAYS));
        assertNull(NotificationRules.threshold(TODAY, null, NotificationRules.DEADLINE_DAYS));
    }
    @Test void inputsStartAtThreeDays() {
        assertNull(NotificationRules.threshold(TODAY, TODAY.plusDays(4), NotificationRules.INPUT_DAYS));
        assertEquals(Integer.valueOf(3), NotificationRules.threshold(TODAY, TODAY.plusDays(3), NotificationRules.INPUT_DAYS));
    }
    @Test void keysAndWords() {
        assertEquals("x:3", NotificationRules.key("x", 3));
        assertEquals("x", NotificationRules.key("x", null));
        assertEquals("tomorrow", NotificationRules.dayWords(1));
        assertEquals("in 3 days", NotificationRules.dayWords(3));
        assertEquals("today", NotificationRules.dayWords(0));
    }
}
