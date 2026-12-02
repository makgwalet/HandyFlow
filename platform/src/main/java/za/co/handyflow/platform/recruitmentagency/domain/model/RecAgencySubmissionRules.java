package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

/** What must be in place before a candidate is sent to a client, according to the agency's own settings. */
public final class RecAgencySubmissionRules {

    private RecAgencySubmissionRules() {}

    public static void check(boolean requireConsent, boolean hasValidConsent, boolean requireAgreement, boolean hasAgreementInForce) {
        if (requireConsent && !hasValidConsent) {
            throw new HandyFlowException(
                    "This candidate has no valid consent to be submitted to clients. Record their consent first",
                    HttpStatus.CONFLICT, "CONSENT_REQUIRED");
        }
        if (requireAgreement && !hasAgreementInForce) {
            throw new HandyFlowException(
                    "This client has no agreement in force. Activate an agreement for them first",
                    HttpStatus.CONFLICT, "AGREEMENT_REQUIRED");
        }
    }
}
