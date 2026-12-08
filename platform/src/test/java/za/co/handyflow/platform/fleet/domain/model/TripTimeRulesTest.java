package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TripTimeRulesTest {

    private static final Instant START = Instant.parse("2026-12-07T06:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @Test
    void anEndInsideTheTripIsKept() {
        Instant end = Instant.parse("2026-12-07T09:30:00Z");
        assertThat(TripTimeRules.resolveEnd(START, end, NOW)).isEqualTo(end);
    }

    @Test
    void noEndTimeMeansNowSoTheTripCanNeverStayActiveForEver() {
        assertThat(TripTimeRules.resolveEnd(START, null, NOW)).isEqualTo(NOW);
    }

    @Test
    void anEndBeforeTheStartIsRefused() {
        assertThatThrownBy(() -> TripTimeRules.resolveEnd(START, START.minusSeconds(1), NOW))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("The trip cannot end before it started");
    }

    @Test
    void endingExactlyAtTheStartIsAllowed() {
        assertThat(TripTimeRules.resolveEnd(START, START, NOW)).isEqualTo(START);
    }

    @Test
    void anEndWellInTheFutureIsRefusedButASmallClockDifferenceIsFine() {
        assertThat(TripTimeRules.resolveEnd(START, NOW.plusSeconds(240), NOW)).isEqualTo(NOW.plusSeconds(240));
        assertThatThrownBy(() -> TripTimeRules.resolveEnd(START, NOW.plusSeconds(301), NOW))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("The trip end time cannot be in the future");
    }

    @Test
    void aTripWithNoStartTimeIsNotBlocked() {
        assertThat(TripTimeRules.resolveEnd(null, NOW, NOW)).isEqualTo(NOW);
    }
}
