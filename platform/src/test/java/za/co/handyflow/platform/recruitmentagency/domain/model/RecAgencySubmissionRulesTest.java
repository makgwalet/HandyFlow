package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What must be in place before a candidate is sent to a client. */
class RecAgencySubmissionRulesTest {

    private static void refused(boolean reqConsent, boolean hasConsent, boolean reqAgreement, boolean hasAgreement, String code) {
        assertThatThrownBy(() -> RecAgencySubmissionRules.check(reqConsent, hasConsent, reqAgreement, hasAgreement))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    @Test
    void withNothingSwitchedOnNothingIsRequired() {
        RecAgencySubmissionRules.check(false, false, false, false);
    }

    @Test
    void whenRequiredAMissingConsentOrAgreementStopsTheSubmission() {
        refused(true, false, false, true, "CONSENT_REQUIRED");
        refused(false, true, true, false, "AGREEMENT_REQUIRED");
        refused(true, false, true, false, "CONSENT_REQUIRED"); // consent is reported first
    }

    @Test
    void whenRequiredAndPresentTheSubmissionGoesAhead() {
        RecAgencySubmissionRules.check(true, true, true, true);
    }
}
