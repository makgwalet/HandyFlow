package za.co.handyflow.platform.complianceservices.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.complianceservices.dto.ClientFlowDtos.SetupStep;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ClientSetupRulesTest {

    @Test
    @DisplayName("A new client has five steps to do, in order, each naming the tab where it is done")
    void fresh() {
        List<SetupStep> s = ClientSetupRules.steps(false, false, false, false, false);
        assertThat(s).extracting(SetupStep::id).containsExactly("crm", "owner", "obligations", "deadlines", "portal");
        assertThat(s).extracting(SetupStep::tab).containsExactly("overview", "overview", "obligations", "deadlines", "portal");
        assertThat(ClientSetupRules.doneCount(s)).isZero();
    }

    @Test
    @DisplayName("Done steps are marked and counted")
    void partly() {
        List<SetupStep> s = ClientSetupRules.steps(true, false, true, false, false);
        assertThat(s).extracting(SetupStep::done).containsExactly(true, false, true, false, false);
        assertThat(ClientSetupRules.doneCount(s)).isEqualTo(2);
        assertThat(ClientSetupRules.doneCount(ClientSetupRules.steps(true, true, true, true, true))).isEqualTo(5);
    }
}
