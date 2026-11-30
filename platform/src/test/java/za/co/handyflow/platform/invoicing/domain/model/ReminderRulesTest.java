package za.co.handyflow.platform.invoicing.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReminderRulesTest {

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");
    private static Instant at(int y, int m, int d, int h, int min) { return ZonedDateTime.of(y, m, d, h, min, 0, 0, SA).toInstant(); }

    @Test void theDefaultsAreTheOldLadder() {
        assertEquals(List.of(1, 3, 7, 14, 30), ReminderRules.Settings.DEFAULT.ladder());
        assertEquals("[1, 3, 7, 14, 30]", java.util.Arrays.toString(ReminderRules.Settings.DEFAULT.ladderArray()));
        assertTrue(ReminderRules.Settings.DEFAULT.enabled());
    }

    @Test void theWordingFollowsThePositionNotTheNumberOfDays() {
        String[] expected = {"Payment reminder", "Second reminder", "Overdue notice", "Urgent: payment required", "Final notice"};
        for (int i = 0; i < 5; i++) assertEquals(expected[i], ReminderRules.label(i, 5), "step " + i);
        assertEquals("Payment reminder", ReminderRules.label(0, 1));
        assertEquals("Payment reminder", ReminderRules.label(0, 2));
        assertEquals("Final notice", ReminderRules.label(1, 2));
        assertEquals("Overdue notice", ReminderRules.label(2, 6));
        assertEquals("Urgent: payment required", ReminderRules.label(4, 6));
        assertEquals("Final notice", ReminderRules.label(5, 6));
    }

    @Test void aLadderIsParsedAndChecked() {
        assertEquals(List.of(2, 10), ReminderRules.parseLadder(" 2, 10 ,"));
        assertEquals(List.of(), ReminderRules.parseLadder(null));
        assertEquals("2,10", ReminderRules.formatLadder(List.of(2, 10)));
        assertNull(ReminderRules.ladderProblem(List.of(1)));
        assertNull(ReminderRules.ladderProblem(List.of(1, 2, 3, 4, 5, 6)));
        assertNotNull(ReminderRules.ladderProblem(List.of()));
        assertNotNull(ReminderRules.ladderProblem(null));
        assertNotNull(ReminderRules.ladderProblem(List.of(1, 2, 3, 4, 5, 6, 7)));
        assertNotNull(ReminderRules.ladderProblem(List.of(0, 3)));
        assertNotNull(ReminderRules.ladderProblem(List.of(5, 3)));
        assertNotNull(ReminderRules.ladderProblem(List.of(3, 3)));
        assertNotNull(ReminderRules.ladderProblem(List.of(1, 366)));
        assertNotNull(ReminderRules.ladderProblem(ReminderRules.parseLadder("1,abc")), "text that is not a number is refused");
    }

    @Test void theSendingHourIsLimitedToBusinessHours() {
        assertNull(ReminderRules.settingsProblem(List.of(1), 8));
        assertNull(ReminderRules.settingsProblem(List.of(1), 6));
        assertNull(ReminderRules.settingsProblem(List.of(1), 16));
        assertNotNull(ReminderRules.settingsProblem(List.of(1), 5));
        assertNotNull(ReminderRules.settingsProblem(List.of(1), 17));
        assertNotNull(ReminderRules.settingsProblem(List.of(), 8));
    }

    @Test void aReminderFoundAtNightWaitsForMorning() {
        // Monday 2026-11-30 at 02:40 -> the same day at 08:00
        assertEquals(at(2026, 11, 30, 8, 0), ReminderRules.notBefore(at(2026, 11, 30, 2, 40), SA, 8, true));
    }

    @Test void aReminderInsideTheWindowGoesNow() {
        Instant noon = at(2026, 11, 30, 12, 0);
        assertEquals(noon, ReminderRules.notBefore(noon, SA, 8, true));
        Instant start = at(2026, 11, 30, 8, 0);
        assertEquals(start, ReminderRules.notBefore(start, SA, 8, true));
    }

    @Test void aReminderAfterHoursWaitsForTheNextDay() {
        assertEquals(at(2026, 12, 1, 8, 0), ReminderRules.notBefore(at(2026, 11, 30, 17, 0), SA, 8, true));
        assertEquals(at(2026, 12, 1, 9, 0), ReminderRules.notBefore(at(2026, 11, 30, 21, 30), SA, 9, true));
    }

    @Test void weekendsAreSkippedWhenAskedAndNotOtherwise() {
        // Saturday 2026-11-28 midday -> Monday 08:00; Friday evening -> Monday 08:00
        assertEquals(at(2026, 11, 30, 8, 0), ReminderRules.notBefore(at(2026, 11, 28, 12, 0), SA, 8, true));
        assertEquals(at(2026, 11, 30, 8, 0), ReminderRules.notBefore(at(2026, 11, 27, 18, 0), SA, 8, true));
        assertEquals(at(2026, 11, 29, 8, 0), ReminderRules.notBefore(at(2026, 11, 28, 18, 0), SA, 8, false));
        Instant sat = at(2026, 11, 28, 12, 0);
        assertEquals(sat, ReminderRules.notBefore(sat, SA, 8, false));
    }

    @Test void theCompanysClockDecidesNotTheServers() {
        // 23:30 UTC on Sunday is 01:30 Monday in South Africa, so the window opens that morning.
        Instant utcSunday = ZonedDateTime.of(2026, 11, 29, 23, 30, 0, 0, ZoneId.of("UTC")).toInstant();
        assertEquals(at(2026, 11, 30, 8, 0), ReminderRules.notBefore(utcSunday, SA, 8, true));
    }
}
