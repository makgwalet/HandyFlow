package za.co.handyflow.platform.usage.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeskUsageRulesTest {

    @Test void storageRoundsUpToWholeMegabytes() {
        assertThat(DeskUsageRules.megabytesUp(0)).isZero();
        assertThat(DeskUsageRules.megabytesUp(1)).isEqualTo(1);
        assertThat(DeskUsageRules.megabytesUp(1024 * 1024)).isEqualTo(1);
        assertThat(DeskUsageRules.megabytesUp(1024 * 1024 + 1)).isEqualTo(2);
    }

    @Test void storageCapAllowsUpToTheLimitExactly() {
        long mb = 1024L * 1024L;
        assertThat(DeskUsageRules.storageAllows(9 * mb, mb, 10)).isTrue();
        assertThat(DeskUsageRules.storageAllows(9 * mb, mb + 1, 10)).isFalse();
        assertThat(DeskUsageRules.storageAllows(100 * mb, mb, null)).isTrue();
        assertThat(DeskUsageRules.storageAllows(100 * mb, mb, 0)).isTrue();
    }

    @Test void rolloutListLimitsWhoIsCapped() {
        assertThat(DeskUsageRules.inRollout("", "abc")).isTrue();
        assertThat(DeskUsageRules.inRollout(null, "abc")).isTrue();
        assertThat(DeskUsageRules.inRollout("x, abc ,y", "abc")).isTrue();
        assertThat(DeskUsageRules.inRollout("x,y", "abc")).isFalse();
    }
}
