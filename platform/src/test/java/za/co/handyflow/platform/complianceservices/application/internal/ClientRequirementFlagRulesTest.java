package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClientRequirementFlagRulesTest {

    @Test
    @DisplayName("no change is refused")
    void unchanged() { assertThat(ClientRequirementFlagRules.problem(true, false, true, false, null)).isEqualTo("Nothing was changed."); }

    @Test
    @DisplayName("tightening needs no reason")
    void tighten() {
        assertThat(ClientRequirementFlagRules.problem(false, false, true, false, null)).isNull();
        assertThat(ClientRequirementFlagRules.problem(true, false, true, true, null)).isNull();
    }

    @Test
    @DisplayName("relaxing mandatory or disqualifying needs a reason of ten characters")
    void relax() {
        assertThat(ClientRequirementFlagRules.problem(true, false, false, false, null)).contains("less strict");
        assertThat(ClientRequirementFlagRules.problem(true, true, true, false, "short")).contains("less strict");
        assertThat(ClientRequirementFlagRules.problem(true, true, true, false, "The client confirmed this")).isNull();
    }
}
