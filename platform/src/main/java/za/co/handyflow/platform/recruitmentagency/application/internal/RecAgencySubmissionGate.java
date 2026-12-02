package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidateConsent;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientAgreement;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyProfile;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencySubmissionRules;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateConsentRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientAgreementRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyProfileRepository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Decides, from the agency's settings, whether a candidate may be sent to a client, and reports which consent and agreement were in place
 * so the submission can keep them as evidence. A consent or agreement that is on file is recorded even when the agency has not switched
 * the check on.
 */
@Component
@RequiredArgsConstructor
public class RecAgencySubmissionGate {

    private final RecAgencyProfileRepository profileRepo;
    private final RecAgencyCandidateConsentRepository consentRepo;
    private final RecAgencyClientAgreementRepository agreementRepo;

    /** The consent and agreement relied on; either may be null when none is on file and the agency does not require one. */
    public record Evidence(UUID consentId, UUID agreementId) {}

    @Transactional(readOnly = true)
    public Evidence assess(UUID tenantId, UUID candidateId, UUID clientId) {
        LocalDate today = LocalDate.now();
        Optional<RecAgencyProfile> profile = profileRepo.findByTenantId(tenantId);
        boolean requireConsent = profile.map(RecAgencyProfile::isRequireSubmissionConsent).orElse(false);
        boolean requireAgreement = profile.map(RecAgencyProfile::isRequireClientAgreement).orElse(false);

        Optional<RecAgencyCandidateConsent> consent = consentRepo.findForCandidate(tenantId, candidateId).stream()
                .filter(c -> "SUBMISSION_TO_CLIENTS".equals(c.getPurpose()) && c.isValidOn(today))
                .findFirst();
        Optional<RecAgencyClientAgreement> agreement = agreementRepo.findForClient(tenantId, clientId).stream()
                .filter(a -> a.isInForce(today))
                .findFirst();

        RecAgencySubmissionRules.check(requireConsent, consent.isPresent(), requireAgreement, agreement.isPresent());
        return new Evidence(consent.map(RecAgencyCandidateConsent::getId).orElse(null),
                agreement.map(RecAgencyClientAgreement::getId).orElse(null));
    }
}
