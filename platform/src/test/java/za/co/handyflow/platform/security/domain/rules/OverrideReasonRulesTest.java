package za.co.handyflow.platform.security.domain.rules;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OverrideReasonRulesTest {

    private static boolean refused(String reason) {
        try { OverrideReasonRules.require(reason, "do it"); return false; } catch (IllegalArgumentException e) { return true; }
    }

    @Test void missingBlankAndThrowawayReasonsAreRefused() {
        assertThat(refused(null)).isEqualTo(true);
        assertThat(refused("")).isEqualTo(true);
        assertThat(refused("      ")).isEqualTo(true);
        assertThat(refused("ok")).isEqualTo(true);
        assertThat(refused("sick")).isEqualTo(true);
    }

    @Test void theMinimumIsCountedAfterTrimming() {
        assertThat(refused("123456789")).isEqualTo(true);
        assertThat(refused("   123456789   ")).isEqualTo(true);
        assertThat(refused("1234567890")).isEqualTo(false);
    }

    @Test void aRealReasonIsKeptTrimmed() {
        assertThat(OverrideReasonRules.require("  Guard called in sick, relief arranged  ", "x")).isEqualTo("Guard called in sick, relief arranged");
    }

    @Test void theMessageSaysWhatToDo() {
        try { OverrideReasonRules.require("no", "dismiss a no-show alert"); } catch (IllegalArgumentException e) {
            assertThat(e.getMessage()).isEqualTo("A reason of at least 10 characters is required to dismiss a no-show alert");
            return;
        }
        throw new AssertionError("should have been refused");
    }
}
