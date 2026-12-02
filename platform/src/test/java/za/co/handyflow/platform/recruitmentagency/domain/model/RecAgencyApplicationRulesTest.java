package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** How a candidate moves while being considered for a role. */
class RecAgencyApplicationRulesTest {

    private static void refused(Runnable r, String code) {
        assertThatThrownBy(r::run).isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    @Test
    void theNormalPathIsAllowedAndTheStageIsNormalised() {
        assertThat(RecAgencyApplicationRules.checkMove("APPLIED", "screening")).isEqualTo("SCREENING");
        assertThat(RecAgencyApplicationRules.checkMove("SCREENING", "SHORTLISTED")).isEqualTo("SHORTLISTED");
        assertThat(RecAgencyApplicationRules.checkMove("SHORTLISTED", "SCREENING")).isEqualTo("SCREENING"); // can go back
        assertThat(RecAgencyApplicationRules.checkMove("SHORTLISTED", "REJECTED")).isEqualTo("REJECTED");
        assertThat(RecAgencyApplicationRules.checkMove("APPLIED", "WITHDRAWN")).isEqualTo("WITHDRAWN");
    }

    @Test
    void skippingScreeningIsRefused() {
        refused(() -> RecAgencyApplicationRules.checkMove("APPLIED", "SHORTLISTED"), "INVALID_MOVE");
        refused(() -> RecAgencyApplicationRules.checkMove("SCREENING", "SCREENING"), "INVALID_MOVE");
    }

    @Test
    void submittedCanOnlyComeFromTheSubmitAction() {
        refused(() -> RecAgencyApplicationRules.checkMove("SHORTLISTED", "SUBMITTED"), "USE_SUBMIT");
    }

    @Test
    void aMadeUpStageIsRefused() {
        refused(() -> RecAgencyApplicationRules.checkMove("APPLIED", "HIRED"), "INVALID_STAGE");
        refused(() -> RecAgencyApplicationRules.checkMove("APPLIED", null), "INVALID_STAGE");
    }

    @Test
    void aFinishedApplicationCannotMove() {
        for (String finished : new String[]{"SUBMITTED", "REJECTED", "WITHDRAWN"}) {
            refused(() -> RecAgencyApplicationRules.checkMove(finished, "SCREENING"), "APPLICATION_FINISHED");
            refused(() -> RecAgencyApplicationRules.checkCanScreen(finished), "APPLICATION_FINISHED");
        }
        RecAgencyApplicationRules.checkCanScreen("APPLIED");
    }

    @Test
    void rejectingNeedsAReason() {
        refused(() -> RecAgencyApplicationRules.checkReason("REJECTED", " "), "REASON_REQUIRED");
        refused(() -> RecAgencyApplicationRules.checkReason("REJECTED", null), "REASON_REQUIRED");
        RecAgencyApplicationRules.checkReason("REJECTED", "Salary expectation too high");
        RecAgencyApplicationRules.checkReason("WITHDRAWN", null);
    }

    @Test
    void scoresAreOneToFiveOrNone() {
        RecAgencyApplicationRules.checkScore(null);
        RecAgencyApplicationRules.checkScore(1);
        RecAgencyApplicationRules.checkScore(5);
        refused(() -> RecAgencyApplicationRules.checkScore(0), "INVALID_SCORE");
        refused(() -> RecAgencyApplicationRules.checkScore(6), "INVALID_SCORE");
    }

    @Test
    void onlyAShortlistedCandidateCanBeSubmitted() {
        RecAgencyApplicationRules.checkCanSubmit("SHORTLISTED");
        refused(() -> RecAgencyApplicationRules.checkCanSubmit("SCREENING"), "NOT_SHORTLISTED");
        refused(() -> RecAgencyApplicationRules.checkCanSubmit("SUBMITTED"), "NOT_SHORTLISTED");
    }

    @Test
    void sourcesAreFromTheKnownList() {
        RecAgencyApplicationRules.checkSource(null);
        RecAgencyApplicationRules.checkSource("REFERRAL");
        refused(() -> RecAgencyApplicationRules.checkSource("TELEPATHY"), "INVALID_SOURCE");
    }
}
