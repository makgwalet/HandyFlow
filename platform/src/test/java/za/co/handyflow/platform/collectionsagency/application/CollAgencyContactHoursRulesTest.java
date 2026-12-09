package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyContactHoursRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyContactHoursRules.Settings;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyContactHoursRulesTest {

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");
    private static Instant at(int y, int m, int d, int h, int min) { return LocalDateTime.of(y, m, d, h, min).atZone(SA).toInstant(); }
    private static Settings on() { return new Settings(true, 6, 21, false, "Africa/Johannesburg", "Council FAQ", false); }

    @Test
    void offByDefaultAllowsEverything() {
        assertTrue(CollAgencyContactHoursRules.check(CollAgencyContactHoursRules.defaults(), at(2026, 12, 6, 3, 0)).allowed());
    }

    @Test
    void weekdayDaytimeIsAllowed() {
        // Wednesday 9 Dec 2026
        assertTrue(CollAgencyContactHoursRules.check(on(), at(2026, 12, 9, 10, 0)).allowed());
        assertTrue(CollAgencyContactHoursRules.check(on(), at(2026, 12, 9, 6, 0)).allowed());
        assertTrue(CollAgencyContactHoursRules.check(on(), at(2026, 12, 9, 21, 0)).allowed());
    }

    @Test
    void beforeSixAndAfterNinePmAreRefused() {
        assertFalse(CollAgencyContactHoursRules.check(on(), at(2026, 12, 9, 5, 59)).allowed());
        assertFalse(CollAgencyContactHoursRules.check(on(), at(2026, 12, 9, 21, 1)).allowed());
        assertTrue(CollAgencyContactHoursRules.check(on(), at(2026, 12, 9, 5, 59)).reason().contains("early"));
        assertTrue(CollAgencyContactHoursRules.check(on(), at(2026, 12, 9, 22, 0)).reason().contains("late"));
    }

    @Test
    void sundayIsRefusedUnlessAllowed() {
        // Sunday 6 Dec 2026
        assertFalse(CollAgencyContactHoursRules.check(on(), at(2026, 12, 6, 10, 0)).allowed());
        Settings sundayOk = new Settings(true, 6, 21, true, "Africa/Johannesburg", null, false);
        assertTrue(CollAgencyContactHoursRules.check(sundayOk, at(2026, 12, 6, 10, 0)).allowed());
    }

    @Test
    void usesTheConfiguredZoneNotUtc() {
        // 04:30 UTC on a Wednesday is 06:30 in Johannesburg: allowed there, refused if the zone were UTC.
        Instant i = Instant.parse("2026-12-09T04:30:00Z");
        assertTrue(CollAgencyContactHoursRules.check(on(), i).allowed());
        Settings utc = new Settings(true, 6, 21, false, "UTC", null, false);
        assertFalse(CollAgencyContactHoursRules.check(utc, i).allowed());
    }

    @Test
    void settingsAreValidated() {
        assertNull(CollAgencyContactHoursRules.settingsProblem(on()));
        assertNotNull(CollAgencyContactHoursRules.settingsProblem(new Settings(true, 21, 6, false, "UTC", null, false)));
        assertNotNull(CollAgencyContactHoursRules.settingsProblem(new Settings(true, -1, 21, false, "UTC", null, false)));
        assertNotNull(CollAgencyContactHoursRules.settingsProblem(new Settings(true, 6, 25, false, "UTC", null, false)));
        assertNotNull(CollAgencyContactHoursRules.settingsProblem(new Settings(true, 6, 21, false, "Mars/Base", null, false)));
        assertNull(CollAgencyContactHoursRules.settingsProblem(new Settings(true, 0, 24, true, "UTC", null, false)));
    }

    @Test
    void loggedLocalTimeIsJudgedLikeAnInstant() {
        java.time.LocalDate wed = java.time.LocalDate.of(2026, 12, 9);
        assertTrue(CollAgencyContactHoursRules.checkLocal(on(), wed, java.time.LocalTime.of(9, 30)).allowed());
        assertFalse(CollAgencyContactHoursRules.checkLocal(on(), wed, java.time.LocalTime.of(5, 59)).allowed());
        assertFalse(CollAgencyContactHoursRules.checkLocal(on(), wed, java.time.LocalTime.of(21, 1)).allowed());
        assertFalse(CollAgencyContactHoursRules.checkLocal(on(), java.time.LocalDate.of(2026, 12, 6), java.time.LocalTime.of(10, 0)).allowed());
        assertTrue(CollAgencyContactHoursRules.checkLocal(CollAgencyContactHoursRules.defaults(), wed, java.time.LocalTime.of(3, 0)).allowed());
    }
}
