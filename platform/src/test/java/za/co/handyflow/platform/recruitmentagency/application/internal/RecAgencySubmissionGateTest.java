package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The submission check reads the agency's settings and reports which consent and agreement were in place. */
class RecAgencySubmissionGateTest {

    private final RecAgencyProfileRepository profiles = mock(RecAgencyProfileRepository.class);
    private final RecAgencyCandidateConsentRepository consents = mock(RecAgencyCandidateConsentRepository.class);
    private final RecAgencyClientAgreementRepository agreements = mock(RecAgencyClientAgreementRepository.class);
    private final RecAgencySubmissionGate gate = new RecAgencySubmissionGate(profiles, consents, agreements);

    private final UUID tenant = UUID.randomUUID(), candidate = UUID.randomUUID(), client = UUID.randomUUID();
    private final LocalDate today = LocalDate.now();

    private void settings(boolean consent, boolean agreement) {
        RecAgencyProfile p = RecAgencyProfile.create(tenant, "Acme");
        p.setSubmissionRules(consent, agreement);
        when(profiles.findByTenantId(tenant)).thenReturn(Optional.of(p));
    }

    private RecAgencyCandidateConsent consent(String purpose, LocalDate granted) {
        return RecAgencyCandidateConsent.record(tenant, candidate, purpose, "EMAIL", null, granted, null, UUID.randomUUID(), "Sam");
    }

    private RecAgencyClientAgreement activeAgreement() {
        RecAgencyClientAgreement a = RecAgencyClientAgreement.create(tenant, client, "TERMS_OF_BUSINESS", "Terms", null, null, null,
                false, null, today.minusDays(1), null, null, null, null, UUID.randomUUID());
        a.activate();
        return a;
    }

    @Test
    void withNoSettingsAndNoRecordsASubmissionGoesAheadWithNoEvidence() {
        when(profiles.findByTenantId(tenant)).thenReturn(Optional.empty());
        RecAgencySubmissionGate.Evidence e = gate.assess(tenant, candidate, client);
        assertThat(e.consentId()).isNull();
        assertThat(e.agreementId()).isNull();
    }

    @Test
    void whenConsentIsRequiredAMissingOrWrongPurposeConsentStopsTheSubmission() {
        settings(true, false);
        assertThatThrownBy(() -> gate.assess(tenant, candidate, client)).isInstanceOf(HandyFlowException.class)
                .hasFieldOrPropertyWithValue("errorCode", "CONSENT_REQUIRED");
        when(consents.findForCandidate(tenant, candidate)).thenReturn(List.of(consent("TALENT_DATABASE", today))); // keeping details is not sharing them
        assertThatThrownBy(() -> gate.assess(tenant, candidate, client)).hasFieldOrPropertyWithValue("errorCode", "CONSENT_REQUIRED");
    }

    @Test
    void aWithdrawnOrExpiredConsentDoesNotCount() {
        settings(true, false);
        RecAgencyCandidateConsent withdrawn = consent("SUBMISSION_TO_CLIENTS", today);
        withdrawn.withdraw("asked", UUID.randomUUID());
        RecAgencyCandidateConsent expired = RecAgencyCandidateConsent.record(tenant, candidate, "SUBMISSION_TO_CLIENTS", "EMAIL", null,
                today.minusMonths(30), today.minusMonths(1), UUID.randomUUID(), "Sam");
        when(consents.findForCandidate(tenant, candidate)).thenReturn(List.of(withdrawn, expired));
        assertThatThrownBy(() -> gate.assess(tenant, candidate, client)).hasFieldOrPropertyWithValue("errorCode", "CONSENT_REQUIRED");
    }

    @Test
    void aValidConsentAndAgreementAreReportedAsEvidence() {
        settings(true, true);
        RecAgencyCandidateConsent c = consent("SUBMISSION_TO_CLIENTS", today);
        RecAgencyClientAgreement a = activeAgreement();
        when(consents.findForCandidate(tenant, candidate)).thenReturn(List.of(c));
        when(agreements.findForClient(tenant, client)).thenReturn(List.of(a));
        RecAgencySubmissionGate.Evidence e = gate.assess(tenant, candidate, client);
        assertThat(e.consentId()).isEqualTo(c.getId());
        assertThat(e.agreementId()).isEqualTo(a.getId());
    }

    @Test
    void whenAnAgreementIsRequiredADraftOneIsNotEnough() {
        settings(false, true);
        RecAgencyClientAgreement draft = RecAgencyClientAgreement.create(tenant, client, "RETAINER", "Draft", null, null, null,
                false, null, today, null, null, null, null, UUID.randomUUID());
        when(agreements.findForClient(tenant, client)).thenReturn(List.of(draft));
        assertThatThrownBy(() -> gate.assess(tenant, candidate, client)).hasFieldOrPropertyWithValue("errorCode", "AGREEMENT_REQUIRED");
    }

    @Test
    void recordsOnFileAreReportedEvenWhenTheChecksAreOff() {
        settings(false, false);
        RecAgencyClientAgreement a = activeAgreement();
        when(agreements.findForClient(tenant, client)).thenReturn(List.of(a));
        assertThat(gate.assess(tenant, candidate, client).agreementId()).isEqualTo(a.getId());
    }
}
