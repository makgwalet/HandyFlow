package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.ReminderLogRules.State;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class ReminderLogRulesTest {

    private static final String TZ = "Africa/Johannesburg";
    private static final ZoneId Z = ZoneId.of(TZ);
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 20, 10, 0);

    private static Instant at(LocalDateTime local) { return local.atZone(Z).toInstant(); }

    @Test
    void sentOffAndNoEmailSayWhy() {
        Instant now = at(START.minusHours(10));
        assertEquals(State.SENT, ReminderLogRules.forecast(true, "a@b.c", now, START, at(START.minusDays(5)), TZ, now).state());
        assertEquals(State.OFF, ReminderLogRules.forecast(false, "a@b.c", null, START, at(START.minusDays(5)), TZ, now).state());
        assertEquals(State.NO_EMAIL, ReminderLogRules.forecast(true, "  ", null, START, at(START.minusDays(5)), TZ, now).state());
        assertEquals(State.NO_EMAIL, ReminderLogRules.forecast(true, null, null, START, at(START.minusDays(5)), TZ, now).state());
    }

    @Test
    void aBookingMoreThanADayAwayIsWaitingAndSaysWhen() {
        var f = ReminderLogRules.forecast(true, "a@b.c", null, START, at(START.minusDays(10)), TZ, at(START.minusDays(3)));
        assertEquals(State.WAITING, f.state());
        assertEquals(START.minusHours(24), f.goesOutFrom());
        assertTrue(f.willSend());
    }

    @Test
    void insideTheWindowItIsDueNow() {
        var f = ReminderLogRules.forecast(true, "a@b.c", null, START, at(START.minusDays(10)), TZ, at(START.minusHours(20)));
        assertEquals(State.DUE_NOW, f.state());
    }

    @Test
    void aRecentBookingWaitsUntilItIsTwelveHoursOld() {
        // made 3 hours ago for tomorrow morning: window already open, but the customer was just told
        Instant now = at(START.minusHours(20));
        var f = ReminderLogRules.forecast(true, "a@b.c", null, START, now.minusSeconds(3 * 3600), TZ, now);
        assertEquals(State.WAITING, f.state());
        assertTrue(f.reason().contains("12 hours"));
        assertEquals(LocalDateTime.ofInstant(now.plusSeconds(9 * 3600), Z), f.goesOutFrom());
    }

    @Test
    void tooCloseToTheStartGetsNoReminder() {
        Instant now = at(START.minusHours(1));
        assertEquals(State.TOO_CLOSE, ReminderLogRules.forecast(true, "a@b.c", null, START, at(START.minusDays(5)), TZ, now).state());
        // made 5 hours before the start: it would only be 12 hours old after the 2-hour cut-off
        Instant made = at(START.minusHours(5));
        assertEquals(State.TOO_CLOSE, ReminderLogRules.forecast(true, "a@b.c", null, START, made, TZ, made.plusSeconds(60)).state());
    }

    /** The log must never promise what the sweep will not do: for every moment, "due now" means exactly what ReminderRules.bookingDue says. */
    @Test
    void agreesWithTheRealSweepRule() {
        Instant[] created = { at(START.minusDays(10)), at(START.minusHours(30)), at(START.minusHours(20)), at(START.minusHours(10)), at(START.minusHours(3)) };
        for (Instant c : created) {
            for (int minutes = -60 * 40; minutes <= 60; minutes += 15) {
                Instant now = at(START).plusSeconds(minutes * 60L);
                if (now.isBefore(c)) continue;
                boolean rule = ReminderRules.bookingDue("CONFIRMED", "a@b.c", null, START, c, TZ, now);
                boolean log = ReminderLogRules.forecast(true, "a@b.c", null, START, c, TZ, now).state() == State.DUE_NOW;
                assertTrue(rule == log, "created " + c + " now " + now + " rule=" + rule + " log=" + log);
            }
        }
    }
}
