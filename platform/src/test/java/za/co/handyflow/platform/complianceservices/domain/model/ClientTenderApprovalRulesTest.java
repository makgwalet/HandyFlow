package za.co.handyflow.platform.complianceservices.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderApprovalRules.State;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ClientTenderApprovalRulesTest {

    @Test
    @DisplayName("only the authorised representative may decide")
    void representativeOnly() {
        assertThat(ClientTenderApprovalRules.decisionProblem(false, "READY_TO_SUBMIT", true)).contains("authorised representative");
        assertThat(ClientTenderApprovalRules.decisionProblem(true, "READY_TO_SUBMIT", true)).isNull();
    }

    @Test
    @DisplayName("the client is asked only once the practice has finished its review")
    void onlyWhenReviewed() {
        assertThat(ClientTenderApprovalRules.decisionProblem(true, "INTERNAL_REVIEW", true)).isNull();
        assertThat(ClientTenderApprovalRules.decisionProblem(true, "DRAFT", true)).contains("not ready for your approval");
        assertThat(ClientTenderApprovalRules.decisionProblem(true, "IN_PREPARATION", true)).contains("not ready");
        assertThat(ClientTenderApprovalRules.decisionProblem(true, "SUBMITTED", true)).contains("not ready");
    }

    @Test
    @DisplayName("nothing to decide when the tender does not need the client's approval")
    void notRequired() {
        assertThat(ClientTenderApprovalRules.decisionProblem(true, "READY_TO_SUBMIT", false)).contains("does not need");
    }

    @Test
    @DisplayName("rejecting needs a reason of at least ten characters")
    void rejection() {
        assertThat(ClientTenderApprovalRules.rejectionProblem(null)).isNotNull();
        assertThat(ClientTenderApprovalRules.rejectionProblem("  short ")).isNotNull();
        assertThat(ClientTenderApprovalRules.rejectionProblem("The price is too high for the scope")).isNull();
    }

    @Test
    @DisplayName("only an approval in force clears the gate; every other state says why it blocks")
    void blockers() {
        assertThat(ClientTenderApprovalRules.blockers(true, State.APPROVED)).isEmpty();
        assertThat(ClientTenderApprovalRules.blockers(false, State.NONE)).isEmpty();
        assertThat(ClientTenderApprovalRules.blockers(true, State.NONE).get(0)).contains("has not approved");
        assertThat(ClientTenderApprovalRules.blockers(true, State.REJECTED).get(0)).contains("rejected");
        assertThat(ClientTenderApprovalRules.blockers(true, State.INVALIDATED).get(0)).contains("no longer applies");
    }

    @Test
    @DisplayName("the fingerprint ignores row order and notices any change")
    void fingerprint() {
        String base = ClientTenderApprovalRules.fingerprint(List.of("a", "b", "c"));
        assertThat(ClientTenderApprovalRules.fingerprint(List.of("c", "a", "b"))).isEqualTo(base);
        assertThat(ClientTenderApprovalRules.fingerprint(List.of("a", "b", "d"))).isNotEqualTo(base);
        assertThat(ClientTenderApprovalRules.fingerprint(List.of("a", "b"))).isNotEqualTo(base);
        assertThat(base).hasSize(24);
    }
}
