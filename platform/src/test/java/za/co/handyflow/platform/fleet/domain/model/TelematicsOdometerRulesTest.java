package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.domain.model.TelematicsOdometerRules.Decision;
import za.co.handyflow.platform.fleet.domain.model.TelematicsOdometerRules.Outcome;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TelematicsOdometerRulesTest {

    private static final int LIMIT = 2_000;

    @Test
    void aHigherReadingWithinTheLimitIsUsedRoundedDown() {
        Decision d = TelematicsOdometerRules.decide(120_000, 120_450.9, LIMIT);
        assertThat(d.accepted()).isTrue();
        assertThat(d.odometer()).isEqualTo(120_450);
    }

    @Test
    void theLimitItselfIsAllowedAndOneKmOverIsNot() {
        assertThat(TelematicsOdometerRules.decide(100_000, 102_000.0, LIMIT).outcome()).isEqualTo(Outcome.ACCEPT);
        assertThat(TelematicsOdometerRules.decide(100_000, 102_001.0, LIMIT).outcome()).isEqualTo(Outcome.TOO_FAR);
    }

    @Test
    void aLowerOrEqualReadingNeverMovesTheVehicle() {
        assertThat(TelematicsOdometerRules.decide(100_000, 100_000.4, LIMIT).outcome()).isEqualTo(Outcome.NOT_HIGHER);
        assertThat(TelematicsOdometerRules.decide(100_000, 99_950.0, LIMIT).outcome()).isEqualTo(Outcome.NOT_HIGHER);
        Decision far = TelematicsOdometerRules.decide(100_000, 500.0, LIMIT);
        assertThat(far.outcome()).isEqualTo(Outcome.BEHIND);          // a new device counting from zero
        assertThat(far.odometer()).isEqualTo(100_000);
    }

    @Test
    void unusableReadingsAreIgnored() {
        assertThat(TelematicsOdometerRules.decide(5, null, LIMIT).outcome()).isEqualTo(Outcome.NO_READING);
        assertThat(TelematicsOdometerRules.decide(5, 0.0, LIMIT).outcome()).isEqualTo(Outcome.NO_READING);
        assertThat(TelematicsOdometerRules.decide(5, -10.0, LIMIT).outcome()).isEqualTo(Outcome.NO_READING);
        assertThat(TelematicsOdometerRules.decide(5, Double.NaN, LIMIT).outcome()).isEqualTo(Outcome.NO_READING);
        assertThat(TelematicsOdometerRules.decide(5, Double.POSITIVE_INFINITY, LIMIT).outcome()).isEqualTo(Outcome.NO_READING);
        assertThat(TelematicsOdometerRules.decide(5, 9.0e12, LIMIT).outcome()).isEqualTo(Outcome.NO_READING);
    }

    @Test
    void aNewVehicleAtZeroTakesASmallFirstReading() {
        assertThat(TelematicsOdometerRules.decide(0, 850.0, LIMIT).accepted()).isTrue();
        assertThat(TelematicsOdometerRules.decide(0, 150_000.0, LIMIT).outcome()).isEqualTo(Outcome.TOO_FAR);
    }

    @Test
    void theBestReadingIsTheHighestUsableOne() {
        assertThat(TelematicsOdometerRules.best(Arrays.asList(100.0, null, 250.5, Double.NaN, -3.0, 249.0))).isEqualTo(250.5);
        assertThat(TelematicsOdometerRules.best(List.of())).isNull();
        assertThat(TelematicsOdometerRules.best(Arrays.asList(null, 0.0))).isNull();
    }

    @Test
    void theJumpLimitHasBounds() {
        assertThat(TelematicsOdometerRules.limitProblem(49)).isNotNull();
        assertThat(TelematicsOdometerRules.limitProblem(50)).isNull();
        assertThat(TelematicsOdometerRules.limitProblem(20_000)).isNull();
        assertThat(TelematicsOdometerRules.limitProblem(20_001)).isNotNull();
    }

    @Test
    void onlyTheReadingsWorthLookingAtAreExplained() {
        Decision tooFar = TelematicsOdometerRules.decide(100, 90_000.0, LIMIT);
        assertThat(TelematicsOdometerRules.explain(tooFar, 100, 90_000.0)).contains("90000 km").contains("jump limit");
        Decision behind = TelematicsOdometerRules.decide(100_000, 500.0, LIMIT);
        assertThat(TelematicsOdometerRules.explain(behind, 100_000, 500.0)).contains("not lowered");
        assertThat(TelematicsOdometerRules.explain(TelematicsOdometerRules.decide(100, 150.0, LIMIT), 100, 150.0)).isNull();
        assertThat(TelematicsOdometerRules.explain(TelematicsOdometerRules.decide(100, 100.0, LIMIT), 100, 100.0)).isNull();
    }
}
