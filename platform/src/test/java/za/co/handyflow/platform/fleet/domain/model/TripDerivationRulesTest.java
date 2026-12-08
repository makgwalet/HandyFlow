package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.domain.model.TripDerivationRules.Fix;
import za.co.handyflow.platform.fleet.domain.model.TripDerivationRules.Params;
import za.co.handyflow.platform.fleet.domain.model.TripDerivationRules.Segment;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TripDerivationRulesTest {

    private static final Params P = Params.defaults();

    private static Instant t(int h, int m) { return LocalDateTime.of(2026, 12, 6, h, m).toInstant(ZoneOffset.UTC); }
    private static Fix f(int h, int m, Boolean ign, Double spd, Double odo) { return new Fix(t(h, m), -26.0, 28.0, spd, odo, ign); }

    @Test
    void aSimpleIgnitionTripIsFoundWithItsKilometres() {
        List<Segment> s = TripDerivationRules.derive(List.of(f(7, 50, false, 0.0, 1000.0), f(8, 0, true, 0.0, 1000.0), f(8, 10, true, 80.0, 1010.0),
                f(8, 20, true, 80.0, 1020.0), f(8, 30, true, 80.0, 1030.0), f(8, 40, true, 60.0, 1036.0), f(8, 45, true, 60.0, 1040.0),
                f(8, 46, false, 0.0, 1040.0), f(9, 30, false, 0.0, 1040.0)), P);
        assertThat(s).hasSize(1);
        assertThat(s.get(0).distanceKm()).isEqualTo(40);
        assertThat(s.get(0).start()).isEqualTo(t(8, 0));
        assertThat(s.get(0).end()).isEqualTo(t(8, 45));
    }

    @Test
    void aShortFuelStopStaysOneTrip() {
        List<Segment> s = TripDerivationRules.derive(List.of(f(8, 0, true, 50.0, 1000.0), f(8, 10, true, 60.0, 1010.0), f(8, 20, true, 60.0, 1020.0),
                f(8, 30, true, 60.0, 1030.0), f(8, 31, false, 0.0, 1030.0), f(8, 40, true, 0.0, 1030.0), f(8, 50, true, 70.0, 1040.0),
                f(9, 0, true, 70.0, 1050.0), f(9, 10, true, 70.0, 1060.0)), P);
        assertThat(s).hasSize(1);
        assertThat(s.get(0).distanceKm()).isEqualTo(60);
    }

    @Test
    void aLongStopSplitsTheDayIntoTwoTrips() {
        List<Segment> s = TripDerivationRules.derive(List.of(f(8, 0, true, 50.0, 1000.0), f(8, 10, true, 60.0, 1010.0), f(8, 20, true, 60.0, 1020.0),
                f(8, 30, true, 60.0, 1030.0), f(8, 31, false, 0.0, 1030.0), f(9, 10, true, 0.0, 1030.0), f(9, 20, true, 70.0, 1040.0),
                f(9, 30, true, 70.0, 1050.0), f(9, 40, true, 70.0, 1060.0)), P);
        assertThat(s).hasSize(2);
    }

    @Test
    void aYardShuffleIsLeftOut() {
        assertThat(TripDerivationRules.derive(List.of(f(8, 0, true, 5.0, 1000.0), f(8, 2, true, 5.0, 1001.0), f(8, 3, false, 0.0, 1001.0)), P)).isEmpty();
    }

    @Test
    void withoutIgnitionDataSpeedDecides() {
        List<Segment> s = TripDerivationRules.derive(List.of(f(8, 0, null, 0.0, 1000.0), f(8, 5, null, 60.0, 1005.0), f(8, 15, null, 70.0, 1015.0),
                f(8, 25, null, 70.0, 1025.0), f(8, 35, null, 70.0, 1035.0), f(9, 0, null, 0.0, 1035.0)), P);
        assertThat(s).hasSize(1);
        assertThat(s.get(0).distanceKm()).isEqualTo(30);
    }

    @Test
    void noOdometerMeansNoSuggestion() {
        assertThat(TripDerivationRules.derive(List.of(f(8, 0, true, 60.0, null), f(8, 10, true, 60.0, null)), P)).isEmpty();
    }

    @Test
    void anOdometerThatWentBackwardsIsLeftOut() {
        assertThat(TripDerivationRules.derive(List.of(f(8, 0, true, 60.0, 2000.0), f(8, 10, true, 60.0, 1900.0)), P)).isEmpty();
    }

    @Test
    void unorderedFixesAreSortedFirst() {
        List<Segment> s = TripDerivationRules.derive(List.of(f(8, 10, true, 60.0, 1010.0), f(8, 5, true, 0.0, 1005.0)), P);
        assertThat(s).hasSize(1);
        assertThat(s.get(0).distanceKm()).isEqualTo(5);
    }

    @Test
    void theStopTimeMustBeBetweenFiveAndOneTwentyMinutes() {
        assertThat(TripDerivationRules.paramsProblem(P)).isNull();
        assertThat(TripDerivationRules.paramsProblem(new Params(4, 3, 2, 5))).isNotNull();
        assertThat(TripDerivationRules.paramsProblem(new Params(121, 3, 2, 5))).isNotNull();
    }
}
