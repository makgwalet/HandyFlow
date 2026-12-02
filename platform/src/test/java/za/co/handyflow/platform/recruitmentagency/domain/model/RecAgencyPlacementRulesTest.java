package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Which stage moves a placement may make by hand, and when it may be placed or fail its guarantee. */
class RecAgencyPlacementRulesTest {

    private static void refused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    @Test
    void theScreensOwnPipelineMovesAreAllowedForwardsAndBack() {
        assertThat(RecAgencyPlacementRules.checkAdvance("SUBMITTED", "CLIENT_REVIEW")).isEqualTo("CLIENT_REVIEW");
        assertThat(RecAgencyPlacementRules.checkAdvance("OFFERED", "client_interview")).isEqualTo("CLIENT_INTERVIEW");
        assertThat(RecAgencyPlacementRules.checkAdvance("CLIENT_INTERVIEW", " rejected_by_client ")).isEqualTo("REJECTED_BY_CLIENT");
    }

    @Test
    void placedCanOnlyBeReachedThroughMarkPlaced() {
        refused(() -> RecAgencyPlacementRules.checkAdvance("OFFERED", "PLACED"), "USE_MARK_PLACED");
        refused(() -> RecAgencyPlacementRules.checkAdvance("OFFERED", "placed"), "USE_MARK_PLACED");
    }

    @Test
    void stagesThatOnlyTheSystemSetCannotBeChosenByHand() {
        refused(() -> RecAgencyPlacementRules.checkAdvance("OFFERED", "COMPLETED"), "INVALID_STAGE");
        refused(() -> RecAgencyPlacementRules.checkAdvance("OFFERED", "FAILED_GUARANTEE"), "INVALID_STAGE");
        refused(() -> RecAgencyPlacementRules.checkAdvance("OFFERED", "GUARANTEE_PERIOD"), "INVALID_STAGE");
    }

    @Test
    void madeUpOrBlankStagesAreRefused() {
        refused(() -> RecAgencyPlacementRules.checkAdvance("SUBMITTED", "NONSENSE"), "INVALID_STAGE");
        refused(() -> RecAgencyPlacementRules.checkAdvance("SUBMITTED", ""), "INVALID_STAGE");
        refused(() -> RecAgencyPlacementRules.checkAdvance("SUBMITTED", null), "INVALID_STAGE");
    }

    @Test
    void aFinishedOrPlacedPlacementCannotBeMovedByHand() {
        for (String done : new String[]{"REJECTED_BY_CLIENT", "WITHDRAWN", "CANDIDATE_DECLINED", "FAILED_GUARANTEE", "COMPLETED"}) {
            refused(() -> RecAgencyPlacementRules.checkAdvance(done, "OFFERED"), "PLACEMENT_FINISHED");
        }
        refused(() -> RecAgencyPlacementRules.checkAdvance("PLACED", "OFFERED"), "PLACEMENT_ALREADY_PLACED");
    }

    @Test
    void markPlacedNeedsALivePipelineStage() {
        for (String open : new String[]{"SUBMITTED", "CLIENT_REVIEW", "CLIENT_INTERVIEW", "OFFERED"}) {
            RecAgencyPlacementRules.checkMarkPlaced(open); // no exception
        }
        refused(() -> RecAgencyPlacementRules.checkMarkPlaced("PLACED"), "ALREADY_PLACED");
        refused(() -> RecAgencyPlacementRules.checkMarkPlaced("WITHDRAWN"), "PLACEMENT_FINISHED");
        refused(() -> RecAgencyPlacementRules.checkMarkPlaced("FAILED_GUARANTEE"), "PLACEMENT_FINISHED");
    }

    @Test
    void aGuaranteeCanOnlyFailFromPlaced() {
        RecAgencyPlacementRules.checkFailGuarantee("PLACED");
        refused(() -> RecAgencyPlacementRules.checkFailGuarantee("OFFERED"), "NOT_PLACED");
        refused(() -> RecAgencyPlacementRules.checkFailGuarantee("COMPLETED"), "NOT_PLACED");
    }
}
