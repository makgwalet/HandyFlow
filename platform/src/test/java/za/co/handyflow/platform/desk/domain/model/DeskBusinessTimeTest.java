package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 2026-12-07 is a Monday. South African time is UTC+2 with no daylight saving. */
class DeskBusinessTimeTest {

    static final DeskBusinessTime.Calendar STD = DeskBusinessTime.Calendar.standard();
    static final ZoneId SA = ZoneId.of("Africa/Johannesburg");

    static Instant at(String local) { return LocalDateTime.parse(local).atZone(SA).toInstant(); }
    static long hours(long h) { return h * 3600; }

    @Test void staysInsideTheSameDay() {
        assertThat(DeskBusinessTime.addWorkingSeconds(at("2026-12-07T10:00:00"), hours(3), STD)).isEqualTo(at("2026-12-07T13:00:00"));
    }

    @Test void rollsOverToTheNextWorkingDay() {
        assertThat(DeskBusinessTime.addWorkingSeconds(at("2026-12-07T15:00:00"), hours(4), STD)).isEqualTo(at("2026-12-08T10:00:00"));
    }

    @Test void endOfDayExactlyStaysOnThatDay() {
        assertThat(DeskBusinessTime.addWorkingSeconds(at("2026-12-07T15:00:00"), hours(2), STD)).isEqualTo(at("2026-12-07T17:00:00"));
    }

    @Test void skipsTheWeekend() {
        assertThat(DeskBusinessTime.addWorkingSeconds(at("2026-12-04T16:00:00"), hours(2), STD)).isEqualTo(at("2026-12-07T09:00:00"));
    }

    @Test void startingOnAWeekendOrAfterHoursWaitsForTheNextOpening() {
        assertThat(DeskBusinessTime.addWorkingSeconds(at("2026-12-05T10:00:00"), hours(1), STD)).isEqualTo(at("2026-12-07T09:00:00"));
        assertThat(DeskBusinessTime.addWorkingSeconds(at("2026-12-07T18:00:00"), hours(1), STD)).isEqualTo(at("2026-12-08T09:00:00"));
        assertThat(DeskBusinessTime.addWorkingSeconds(at("2026-12-07T05:00:00"), hours(1), STD)).isEqualTo(at("2026-12-07T09:00:00"));
    }

    @Test void skipsHolidays() {
        DeskBusinessTime.Calendar withHoliday = new DeskBusinessTime.Calendar(SA, STD.start(), STD.end(), STD.days(),
                Set.of(LocalDate.of(2026, 12, 7)));
        assertThat(DeskBusinessTime.addWorkingSeconds(at("2026-12-04T16:00:00"), hours(2), withHoliday)).isEqualTo(at("2026-12-08T09:00:00"));
    }

    @Test void aFullDaySpanAcrossSeveralDays() {
        assertThat(DeskBusinessTime.addWorkingSeconds(at("2026-12-07T08:00:00"), hours(24), STD)).isEqualTo(at("2026-12-09T14:00:00"));
    }

    @Test void zeroOrNegativeReturnsTheStart() {
        Instant t = at("2026-12-05T10:00:00");
        assertThat(DeskBusinessTime.addWorkingSeconds(t, 0, STD)).isEqualTo(t);
        assertThat(DeskBusinessTime.addWorkingSeconds(t, -5, STD)).isEqualTo(t);
    }

    @Test void countsWorkingTimeBetweenTwoMoments() {
        assertThat(DeskBusinessTime.workingSecondsBetween(at("2026-12-04T16:00:00"), at("2026-12-07T10:00:00"), STD)).isEqualTo(hours(3));
        assertThat(DeskBusinessTime.workingSecondsBetween(at("2026-12-05T10:00:00"), at("2026-12-06T12:00:00"), STD)).isZero();
        assertThat(DeskBusinessTime.workingSecondsBetween(at("2026-12-07T12:00:00"), at("2026-12-07T10:00:00"), STD)).isZero();
        assertThat(DeskBusinessTime.workingSecondsBetween(at("2026-12-07T06:00:00"), at("2026-12-07T20:00:00"), STD)).isEqualTo(hours(9));
    }

    @Test void addingThenMeasuringGivesBackTheSameAmount() {
        for (String start : new String[]{"2026-12-07T08:00:00", "2026-12-04T16:30:00", "2026-12-05T11:00:00", "2026-12-07T19:00:00"}) {
            for (long h : new long[]{1, 5, 9, 20, 47}) {
                Instant from = at(start);
                Instant to = DeskBusinessTime.addWorkingSeconds(from, hours(h), STD);
                assertThat(DeskBusinessTime.workingSecondsBetween(from, to, STD)).as(start + " +" + h + "h").isEqualTo(hours(h));
            }
        }
    }

    @Test void daylightSavingIsHandledByTheZone() {
        ZoneId london = ZoneId.of("Europe/London");
        DeskBusinessTime.Calendar everyDay = new DeskBusinessTime.Calendar(london, LocalTime.of(9, 0), LocalTime.of(17, 0),
                Set.of(DayOfWeek.values()), Set.of());
        // Clocks go forward on Sunday 2026-03-29, so Sunday 09:00 is 08:00 UTC and the 8-hour day ends at 16:00 UTC.
        Instant from = Instant.parse("2026-03-28T17:00:00Z");
        assertThat(DeskBusinessTime.addWorkingSeconds(from, hours(8), everyDay)).isEqualTo(Instant.parse("2026-03-29T16:00:00Z"));
    }

    @Test void addHoursUsesWorkingTimeOnlyWhenAsked() {
        Instant from = at("2026-12-04T16:00:00");
        assertThat(DeskBusinessTime.addHours(from, 2, false, STD)).isEqualTo(at("2026-12-04T18:00:00"));
        assertThat(DeskBusinessTime.addHours(from, 2, true, STD)).isEqualTo(at("2026-12-07T09:00:00"));
    }

    @Test void aBadCalendarIsRefused() {
        assertThatThrownBy(() -> new DeskBusinessTime.Calendar(SA, LocalTime.of(17, 0), LocalTime.of(8, 0), STD.days(), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DeskBusinessTime.Calendar(SA, LocalTime.of(8, 0), LocalTime.of(17, 0), Set.of(), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
