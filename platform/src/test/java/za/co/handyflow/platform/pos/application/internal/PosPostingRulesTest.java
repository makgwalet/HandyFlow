package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PosPostingRulesTest {

    @Test void theFourOutcomes() {
        assertThat(PosPostingRules.notDue().status()).isEqualTo("NOT_DUE");
        assertThat(PosPostingRules.posted().status()).isEqualTo("POSTED");
        assertThat(PosPostingRules.skipped().status()).isEqualTo("SKIPPED");
        assertThat(PosPostingRules.failed("x").status()).isEqualTo("FAILED");
        assertThat(PosPostingRules.posted().error()).isNull();
    }

    @Test void aFailureAlwaysSaysSomethingAndIsCutToWhatTheColumnHolds() {
        assertThat(PosPostingRules.failed(null).error()).isNotBlank();
        assertThat(PosPostingRules.failed("   ").error()).isNotBlank();
        assertThat(PosPostingRules.failed(" reason ").error()).isEqualTo("reason");
        assertThat(PosPostingRules.failed("x".repeat(900)).error()).hasSize(500);
    }

    @Test void onlyFailedSessionsNeedAttention() {
        assertThat(PosPostingRules.needsAttention("FAILED")).isTrue();
        for (String s : new String[]{"POSTED", "NOT_DUE", "SKIPPED", null}) assertThat(PosPostingRules.needsAttention(s)).isFalse();
    }

    @Test void aClosedSessionWithNoRecordIsNeverAttemptedAndAnythingElseIsNot() {
        assertThat(PosPostingRules.neverAttempted(true, null)).isTrue();
        assertThat(PosPostingRules.neverAttempted(true, " ")).isTrue();
        assertThat(PosPostingRules.neverAttempted(false, null)).isFalse();      // still open
        for (String s : new String[]{"POSTED", "NOT_DUE", "SKIPPED", "FAILED"}) assertThat(PosPostingRules.neverAttempted(true, s)).isFalse();
    }
}
