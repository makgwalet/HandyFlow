package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RequirementFlagRulesTest {

    @Test
    @DisplayName("relaxing a mandatory or disqualifying line is a downgrade; tightening is not")
    void downgradeDetection() {
        assertThat(RequirementFlagRules.isDowngrade(true, false, false, false)).isTrue();
        assertThat(RequirementFlagRules.isDowngrade(true, true, true, false)).isTrue();
        assertThat(RequirementFlagRules.isDowngrade(false, false, true, false)).isFalse();
        assertThat(RequirementFlagRules.isDowngrade(true, false, true, true)).isFalse();
    }

    @Test
    void downgradeNeedsAReasonOfTenCharacters() {
        assertThat(RequirementFlagRules.problem(true, false, false, false, null)).contains("less strict");
        assertThat(RequirementFlagRules.problem(true, false, false, false, "  too short ")).contains("less strict");
        assertThat(RequirementFlagRules.problem(true, false, false, false, "Authority confirmed in writing")).isNull();
    }

    @Test
    void tighteningNeedsNoReason() {
        assertThat(RequirementFlagRules.problem(false, false, true, false, null)).isNull();
        assertThat(RequirementFlagRules.problem(true, false, true, true, null)).isNull();
    }

    @Test
    void anUnchangedLineIsRefused() {
        assertThat(RequirementFlagRules.problem(true, false, true, false, "whatever reason here")).isEqualTo("Nothing was changed.");
    }
}
