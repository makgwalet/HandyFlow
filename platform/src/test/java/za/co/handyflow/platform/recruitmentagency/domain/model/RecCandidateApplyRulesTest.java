package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Self-apply and showing roles to candidates. */
class RecCandidateApplyRulesTest {

    private static void refused(Runnable r, String code) {
        assertThatThrownBy(r::run).isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    @Test
    void anOpenShownRoleTakesAnApplication() {
        RecCandidateApplyRules.checkCanApply("OPEN", true, "ACTIVE", true, false);
    }

    @Test
    void closedOrHiddenRolesAreNotAvailable() {
        refused(() -> RecCandidateApplyRules.checkCanApply("FILLED", true, "ACTIVE", true, false), "ROLE_NOT_AVAILABLE");
        refused(() -> RecCandidateApplyRules.checkCanApply("OPEN", false, "ACTIVE", true, false), "ROLE_NOT_AVAILABLE");
    }

    @Test
    void doNotContactConsentAndDuplicatesAreRefused() {
        refused(() -> RecCandidateApplyRules.checkCanApply("OPEN", true, "DO_NOT_CONTACT", true, false), "CANDIDATE_DO_NOT_CONTACT");
        refused(() -> RecCandidateApplyRules.checkCanApply("OPEN", true, "ACTIVE", false, false), "CONSENT_REQUIRED");
        refused(() -> RecCandidateApplyRules.checkCanApply("OPEN", true, "ACTIVE", true, true), "ALREADY_APPLIED");
    }

    @Test
    void showingARoleNeedsItToBeOpenAndDescribed() {
        RecCandidateApplyRules.checkVisibility(true, "Great job", "OPEN");
        RecCandidateApplyRules.checkVisibility(false, null, "FILLED");
        refused(() -> RecCandidateApplyRules.checkVisibility(true, " ", "OPEN"), "SUMMARY_REQUIRED");
        refused(() -> RecCandidateApplyRules.checkVisibility(true, "x", "ON_HOLD"), "ROLE_NOT_OPEN");
    }
}
