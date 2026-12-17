package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class PosRetryRulesTest {
    private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");
    private static Instant ago(long minutes) { return NOW.minus(Duration.ofMinutes(minutes)); }

    @Test void aFailedShiftIsDueOnceTheGapHasPassed() {
        assertThat(PosRetryRules.due("FAILED", ago(600), ago(30), 1, 5, 30, NOW)).isTrue();
        assertThat(PosRetryRules.due("FAILED", ago(600), ago(29), 1, 5, 30, NOW)).isFalse();
    }

    @Test void theWaitGrowsWithEachAttempt() {
        assertThat(PosRetryRules.due("FAILED", ago(600), ago(59), 2, 5, 30, NOW)).isFalse();   // 2 x 30 = 60
        assertThat(PosRetryRules.due("FAILED", ago(600), ago(60), 2, 5, 30, NOW)).isTrue();
        assertThat(PosRetryRules.due("FAILED", ago(600), ago(30), 0, 5, 30, NOW)).isTrue();    // never less than one gap
    }

    @Test void aShiftThatUsedItsAttemptsIsLeftForAPerson() {
        assertThat(PosRetryRules.due("FAILED", ago(9000), ago(5000), 5, 5, 30, NOW)).isFalse();
    }

    @Test void aStuckPendingShiftIsRetriedButANewOneIsNot() {
        assertThat(PosRetryRules.due("PENDING", ago(45), null, 0, 3, 30, NOW)).isTrue();   // closed 45 min ago, gap counted from the close
        assertThat(PosRetryRules.due("PENDING", ago(5), null, 0, 3, 1, NOW)).isFalse();    // inside the grace period
    }

    @Test void postedAndOtherStatusesAreNeverRetried() {
        for (String s : new String[]{"POSTED", "NOT_DUE", "SKIPPED", null})
            assertThat(PosRetryRules.due(s, ago(600), ago(600), 1, 5, 30, NOW)).isFalse();
    }

    @Test void withoutBothNumbersNothingIsDue() {
        assertThat(PosRetryRules.due("FAILED", ago(600), ago(600), 1, 0, 30, NOW)).isFalse();
        assertThat(PosRetryRules.due("FAILED", ago(600), ago(600), 1, 5, 0, NOW)).isFalse();
    }
}
