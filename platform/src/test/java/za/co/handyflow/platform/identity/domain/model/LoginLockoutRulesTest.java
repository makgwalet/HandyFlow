package za.co.handyflow.platform.identity.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.identity.domain.model.LoginLockoutRules.State;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class LoginLockoutRulesTest {
    private static final Instant T0 = Instant.parse("2026-12-22T10:00:00Z");
    private static Instant at(long seconds) { return T0.plusSeconds(seconds); }

    @Test
    void neverOffAndAlwaysInsideThePlatformLimits() {
        assertThat(LoginLockoutRules.attempts(null) == 5).isTrue();
        assertThat(LoginLockoutRules.attempts(0) == 5).isTrue();
        assertThat(LoginLockoutRules.attempts(2) == 5).isTrue();
        assertThat(LoginLockoutRules.attempts(-5) == 5).isTrue();
        assertThat(LoginLockoutRules.attempts(3) == 3).isTrue();
        assertThat(LoginLockoutRules.attempts(10) == 10).isTrue();
        assertThat(LoginLockoutRules.attempts(11) == 10).isTrue();
        assertThat(LoginLockoutRules.attempts(50) == 10).isTrue();
    }

    @Test
    void minutesDefaultToFifteenAreRaisedToFiveAndHeldToADay() {
        assertThat(LoginLockoutRules.minutes(null) == 15).isTrue();
        assertThat(LoginLockoutRules.minutes(0) == 5).isTrue();
        assertThat(LoginLockoutRules.minutes(4) == 5).isTrue();
        assertThat(LoginLockoutRules.minutes(5) == 5).isTrue();
        assertThat(LoginLockoutRules.minutes(1440) == 1440).isTrue();
        assertThat(LoginLockoutRules.minutes(99999) == 1440).isTrue();
    }

    @Test
    void aCompanyCannotSetZeroOrStepOutsideTheLimits() {
        String why = "because we decided";
        assertThat(LoginLockoutRules.settingProblem(5, 15, why)).isNull();
        assertThat(LoginLockoutRules.settingProblem(3, 5, why)).isNull();
        assertThat(LoginLockoutRules.settingProblem(10, 1440, why)).isNull();
        assertThat(LoginLockoutRules.settingProblem(0, 15, why)).isNotNull();
        assertThat(LoginLockoutRules.settingProblem(2, 15, why)).isNotNull();
        assertThat(LoginLockoutRules.settingProblem(11, 15, why)).isNotNull();
        assertThat(LoginLockoutRules.settingProblem(null, 15, why)).isNotNull();
        assertThat(LoginLockoutRules.settingProblem(5, 4, why)).isNotNull();
        assertThat(LoginLockoutRules.settingProblem(5, 0, why)).isNotNull();
        assertThat(LoginLockoutRules.settingProblem(5, 1441, why)).isNotNull();
        assertThat(LoginLockoutRules.settingProblem(5, null, why)).isNotNull();
        assertThat(LoginLockoutRules.settingProblem(5, 15, "no")).isNotNull();
        assertThat(LoginLockoutRules.settingProblem(0, 15, why).contains("cannot be switched off")).isTrue();
    }

    @Test
    void theNthWrongPasswordInThePeriodLocksForThePeriod() {
        State s = State.NONE;
        s = LoginLockoutRules.onFailure(s, at(0), 3, 15);
        assertThat(s.failed() == 1 && !LoginLockoutRules.locked(s, at(1))).isTrue();
        s = LoginLockoutRules.onFailure(s, at(60), 3, 15);
        assertThat(s.failed() == 2 && !LoginLockoutRules.locked(s, at(61))).isTrue();
        s = LoginLockoutRules.onFailure(s, at(120), 3, 15);
        assertThat(LoginLockoutRules.locked(s, at(121))).isTrue();
        assertThat(s.lockedUntil()).isEqualTo(at(120 + 900));
        assertThat(s.failed() == 0).isTrue();
    }

    @Test
    void wrongPasswordsSpreadOverMoreThanThePeriodStartAgain() {
        State s = LoginLockoutRules.onFailure(State.NONE, at(0), 3, 15);
        s = LoginLockoutRules.onFailure(s, at(600), 3, 15);
        s = LoginLockoutRules.onFailure(s, at(900), 3, 15);          // exactly the period after the first: a new count
        assertThat(s.failed() == 1).isTrue();
        assertThat(LoginLockoutRules.locked(s, at(901))).isFalse();
        State t = LoginLockoutRules.onFailure(LoginLockoutRules.onFailure(State.NONE, at(0), 3, 15), at(899), 3, 15);
        assertThat(t.failed() == 2).isTrue();
    }

    @Test
    void theLockEndsByItselfAndNothingChangesWhileLocked() {
        State locked = new State(0, null, at(900));
        assertThat(LoginLockoutRules.locked(locked, at(899))).isTrue();
        assertThat(LoginLockoutRules.locked(locked, at(900))).isFalse();
        assertThat(LoginLockoutRules.onFailure(locked, at(100), 3, 15)).isEqualTo(locked);
        State after = LoginLockoutRules.onFailure(locked, at(901), 3, 15);
        assertThat(after.failed() == 1 && after.lockedUntil() == null).isTrue();
    }

    @Test
    void minutesLeftRoundsUpAndIsZeroWhenFree() {
        State locked = new State(0, null, at(900));
        assertThat(LoginLockoutRules.minutesLeft(locked, at(0)) == 15).isTrue();
        assertThat(LoginLockoutRules.minutesLeft(locked, at(1)) == 15).isTrue();
        assertThat(LoginLockoutRules.minutesLeft(locked, at(840)) == 1).isTrue();
        assertThat(LoginLockoutRules.minutesLeft(locked, at(899)) == 1).isTrue();
        assertThat(LoginLockoutRules.minutesLeft(locked, at(899).plusMillis(500)) == 1).isTrue();
        assertThat(LoginLockoutRules.minutesLeft(locked, at(900)) == 0).isTrue();
        assertThat(LoginLockoutRules.minutesLeft(State.NONE, at(0)) == 0).isTrue();
        assertThat(LoginLockoutRules.minutesLeft(null, at(0)) == 0).isTrue();
    }

    @Test
    void offMeansNothingIsKept() {
        assertThat(LoginLockoutRules.onFailure(new State(2, T0, null), at(5), 0, 15)).isEqualTo(State.NONE);
    }

    @Test
    void theMessageAndTheKeyAreTidy() {
        assertThat(LoginLockoutRules.lockedMessage(1)).isEqualTo("Too many wrong passwords. Try again in 1 minute.");
        assertThat(LoginLockoutRules.lockedMessage(15)).isEqualTo("Too many wrong passwords. Try again in 15 minutes.");
        assertThat(LoginLockoutRules.key("  Ann@Example.CO.za ")).isEqualTo("ann@example.co.za");
        assertThat(LoginLockoutRules.key(null)).isEqualTo("");
        assertThat(LoginLockoutRules.key("a".repeat(400)).length() == 320).isTrue();
    }

    @Test
    void aCompanysOwnNumbersAreCheckedAndNeedAReason() {
        String why = "Agreed with the owner";
        assertThat(LoginLockoutRules.settingProblem(5, 15, why) == null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(0, 15, why) != null).as("0 can no longer switch the company off").isTrue();
        assertThat(LoginLockoutRules.settingProblem(3, 5, why) == null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(10, 1440, why) == null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(50, 1440, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(5, 4, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(2, 15, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(1, 15, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(51, 15, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(-1, 15, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(null, 15, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(5, 0, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(5, 1441, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(5, null, why) != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(5, 15, "four") != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(5, 15, "  fiv ") != null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(5, 15, "five!") == null).isTrue();
        assertThat(LoginLockoutRules.settingProblem(5, 15, null) != null).isTrue();
        assertThat(LoginLockoutRules.reasonProblem("12345") == null && LoginLockoutRules.reasonProblem("1234") != null).isTrue();
    }
}
