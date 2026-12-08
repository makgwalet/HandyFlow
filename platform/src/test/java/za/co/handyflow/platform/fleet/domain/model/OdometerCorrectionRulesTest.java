package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OdometerCorrectionRulesTest {
    @Test
    void aTypoCanBeCorrectedDownWithAReason() {
        assertThat(OdometerCorrectionRules.problem(1_500_000, 150_000, "Typed an extra digit on 3 Nov")).isNull();
    }

    @Test
    void needsAValueAndAReason() {
        assertThat(OdometerCorrectionRules.problem(1000, null, "long enough reason")).contains("correct odometer");
        assertThat(OdometerCorrectionRules.problem(1000, 900, "typo")).contains("Say why");
        assertThat(OdometerCorrectionRules.problem(1000, 900, null)).contains("Say why");
        assertThat(OdometerCorrectionRules.problem(1000, 900, "          ")).contains("Say why");
    }

    @Test
    void sanityLimits() {
        assertThat(OdometerCorrectionRules.problem(1000, -1, "long enough reason")).contains("negative");
        assertThat(OdometerCorrectionRules.problem(1000, 5_000_001, "long enough reason")).contains("beyond");
        assertThat(OdometerCorrectionRules.problem(1000, 1000, "long enough reason")).contains("already");
    }
}
