package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.LogbookSummary.Leg;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LogbookSummaryTest {

    private static final Instant T = Instant.parse("2026-06-01T08:00:00Z");

    private static Leg leg(String driver, String type, int start, int end) {
        return new Leg(T, driver, type, "A → B", start, end);
    }

    @Test
    void emptyLogbookHasNothing() {
        LogbookSummary s = LogbookSummary.from(List.of(), true);
        assertThat(s.totalKm()).isZero();
        assertThat(s.openingOdometer()).isNull();
        assertThat(s.lines()).isEmpty();
    }

    @Test
    void totalIsClosingLessOpeningAndGapIsPrivate() {
        LogbookSummary s = LogbookSummary.from(List.of(
                leg("A", "BUSINESS", 1000, 1100),
                leg("A", "BUSINESS", 1150, 1250)), true);
        assertThat(s.openingOdometer()).isEqualTo(1000);
        assertThat(s.closingOdometer()).isEqualTo(1250);
        assertThat(s.totalKm()).isEqualTo(250);
        assertThat(s.businessKm()).isEqualTo(200);
        assertThat(s.unloggedKm()).isEqualTo(50);
        assertThat(s.privateKm()).isEqualTo(50);
        assertThat(s.businessPercent()).isEqualTo(80.0);
        assertThat(s.lines()).hasSize(3);
        assertThat(s.lines().get(1).notLogged()).isTrue();
        assertThat(s.lines().get(1).route()).isEqualTo("Not logged: odometer moved 50 km with no trip recorded");
    }

    @Test
    void commuteCountsAsPrivate() {
        LogbookSummary s = LogbookSummary.from(List.of(
                leg("A", "BUSINESS", 0, 60), leg("A", "COMMUTE", 60, 100)), true);
        assertThat(s.businessKm()).isEqualTo(60);
        assertThat(s.privateKm()).isEqualTo(40);
        assertThat(s.unloggedKm()).isZero();
    }

    @Test
    void driverLogbookDoesNotInventGaps() {
        LogbookSummary s = LogbookSummary.from(List.of(
                leg("A", "BUSINESS", 1000, 1100),
                leg("A", "BUSINESS", 1150, 1250)), false);
        assertThat(s.unloggedKm()).isZero();
        assertThat(s.totalKm()).isEqualTo(200);
        assertThat(s.lines()).hasSize(2);
    }

    @Test
    void overlappingTripsAreCountedNotHidden() {
        LogbookSummary s = LogbookSummary.from(List.of(
                leg("A", "BUSINESS", 1000, 1100),
                leg("B", "BUSINESS", 1090, 1200)), true);
        assertThat(s.overlapCount()).isEqualTo(1);
        assertThat(s.unloggedKm()).isZero();
    }

    @Test
    void modelHasDocNumberFingerprintAndMissingKmWarning() {
        LogbookSummary s = LogbookSummary.from(List.of(leg("A", "BUSINESS", 1000, 1100), leg("A", "PRIVATE", 1200, 1300)), true);
        FleetLogbookModel m = FleetLogbookModel.of(s, "Kalahari Haulage", "CA 123-456", "Isuzu NPR", null, null,
                LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28), ZonedDateTime.of(2027, 3, 1, 9, 0, 0, 0, ZoneId.of("Africa/Johannesburg")));
        assertThat(m.docNumber()).isEqualTo("LOG-2027-CA123456");
        assertThat(m.fingerprint()).hasSize(12);
        assertThat(m.hasUnlogged()).isTrue();
        assertThat(m.total()).isEqualTo("300 km");
        assertThat(m.footerText()).contains("LOG-2027-CA123456").contains(m.fingerprint());
        assertThat(m.rows()).hasSize(3);
    }
}
