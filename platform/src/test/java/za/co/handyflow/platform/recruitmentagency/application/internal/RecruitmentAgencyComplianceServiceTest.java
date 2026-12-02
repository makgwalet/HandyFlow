package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Agreements, consent and settings: company isolation, state rules and what gets saved. */
class RecruitmentAgencyComplianceServiceTest {

    private final RecAgencyClientAgreementRepository agreements = mock(RecAgencyClientAgreementRepository.class);
    private final RecAgencyCandidateConsentRepository consents = mock(RecAgencyCandidateConsentRepository.class);
    private final RecAgencyClientRepository clients = mock(RecAgencyClientRepository.class);
    private final RecAgencyCandidateRepository candidates = mock(RecAgencyCandidateRepository.class);
    private final RecAgencyProfileRepository profiles = mock(RecAgencyProfileRepository.class);

    private final UUID tenantUuid = UUID.randomUUID();
    private final TenantId tenant = TenantId.of(tenantUuid);
    private final UUID user = UUID.randomUUID(), clientId = UUID.randomUUID(), candidateId = UUID.randomUUID();
    private final LocalDate today = LocalDate.now();
    private RecruitmentAgencyComplianceService service;

    @BeforeEach
    void setUp() {
        service = new RecruitmentAgencyComplianceService(agreements, consents, clients, candidates, profiles);
    }

    private void clientExists() {
        when(clients.findActiveById(eq(tenantUuid), eq(clientId))).thenReturn(
                Optional.of(RecAgencyClient.create(tenantUuid, "Acme", null, null, null, null, null, null, null)));
    }

    private void candidateExists() {
        when(candidates.findByTenantAndId(tenantUuid, candidateId)).thenReturn(
                Optional.of(RecAgencyCandidate.create(tenantUuid, "Jane", null, null, null, null, null, null)));
    }

    private AgreementRequest agreement(String type, LocalDate from, LocalDate to) {
        return new AgreementRequest(type, "Terms 2026", new BigDecimal("17.50"), 90, 30, false, null, from, to, null, null, null);
    }

    private RecAgencyClientAgreement draft() {
        RecAgencyClientAgreement a = RecAgencyClientAgreement.create(tenantUuid, clientId, "TERMS_OF_BUSINESS", "Terms", null, null, null,
                false, null, today, null, null, null, null, user);
        when(agreements.findByTenantAndId(tenantUuid, a.getId())).thenReturn(Optional.of(a));
        return a;
    }

    private static void refused(Runnable r, String code) {
        assertThatThrownBy(r::run).isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    // ── agreements ──────────────────────────────────────────────────────────

    @Test
    void anAgreementIsSavedAsADraftNotInForce() {
        clientExists();
        AgreementResponse r = service.createAgreement(tenant, clientId, agreement("TERMS_OF_BUSINESS", today, null), user);
        assertThat(r.status()).isEqualTo("DRAFT");
        assertThat(r.inForce()).isFalse();
        verify(agreements).save(any(RecAgencyClientAgreement.class));
    }

    @Test
    void anAgreementForAnotherCompanysClientIsNotFound() {
        when(clients.findActiveById(any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.createAgreement(tenant, clientId, agreement("RETAINER", today, null), user))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(agreements, never()).save(any());
    }

    @Test
    void badAgreementDetailsAreRefusedAndNotSaved() {
        clientExists();
        refused(() -> service.createAgreement(tenant, clientId, agreement("NONSENSE", today, null), user), "INVALID_AGREEMENT");
        refused(() -> service.createAgreement(tenant, clientId, agreement("RETAINER", today, today.minusDays(1)), user), "INVALID_AGREEMENT");
        verify(agreements, never()).save(any());
    }

    @Test
    void activatingMakesItInForceAndItCannotBeEditedAfterwards() {
        RecAgencyClientAgreement a = draft();
        AgreementResponse r = service.activateAgreement(tenant, a.getId());
        assertThat(r.status()).isEqualTo("ACTIVE");
        assertThat(r.inForce()).isTrue();
        refused(() -> service.updateAgreement(tenant, a.getId(), agreement("RETAINER", today, null)), "AGREEMENT_NOT_DRAFT");
        refused(() -> service.activateAgreement(tenant, a.getId()), "AGREEMENT_NOT_DRAFT");
    }

    @Test
    void terminatingEndsItAndKeepsTheReason() {
        RecAgencyClientAgreement a = draft();
        refused(() -> service.terminateAgreement(tenant, a.getId(), "x"), "AGREEMENT_NOT_ACTIVE"); // still a draft
        service.activateAgreement(tenant, a.getId());
        AgreementResponse r = service.terminateAgreement(tenant, a.getId(), "Client moved to another agency");
        assertThat(r.status()).isEqualTo("TERMINATED");
        assertThat(r.inForce()).isFalse();
        assertThat(r.terminationReason()).isEqualTo("Client moved to another agency");
    }

    @Test
    void anAgreementOfAnotherCompanyIsNotFound() {
        UUID id = UUID.randomUUID();
        when(agreements.findByTenantAndId(tenantUuid, id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.activateAgreement(tenant, id)).isInstanceOf(ResourceNotFoundException.class);
    }

    // ── consent ─────────────────────────────────────────────────────────────

    @Test
    void aConsentIsRecordedWithTheWordingVersionAndWhoRecordedIt() {
        candidateExists();
        ConsentResponse r = service.recordConsent(tenant, candidateId,
                new RecordConsentRequest("SUBMISSION_TO_CLIENTS", "EMAIL", today, null, "email 1 Dec"), user, "Sam");
        assertThat(r.valid()).isTrue();
        assertThat(r.state()).isEqualTo("VALID");
        assertThat(r.statementVersion()).isEqualTo(RecAgencyConsentRules.VERSION);
        assertThat(r.expiresOn()).isEqualTo(today.plusMonths(24));
        assertThat(r.recordedByName()).isEqualTo("Sam");
        verify(consents).save(any(RecAgencyCandidateConsent.class));
    }

    @Test
    void aFutureDatedOrUnknownConsentIsRefused() {
        candidateExists();
        refused(() -> service.recordConsent(tenant, candidateId,
                new RecordConsentRequest("SUBMISSION_TO_CLIENTS", "EMAIL", today.plusDays(2), null, null), user, "Sam"), "INVALID_CONSENT");
        refused(() -> service.recordConsent(tenant, candidateId,
                new RecordConsentRequest("NONSENSE", "EMAIL", today, null, null), user, "Sam"), "INVALID_CONSENT");
        verify(consents, never()).save(any());
    }

    @Test
    void aCandidateOfAnotherCompanyHasNoConsentsToReadOrAdd() {
        when(candidates.findByTenantAndId(any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.listConsents(tenant, candidateId)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.recordConsent(tenant, candidateId,
                new RecordConsentRequest("TALENT_DATABASE", "EMAIL", today, null, null), user, "Sam")).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(consents);
    }

    @Test
    void withdrawingMakesAConsentInvalidAndCannotBeDoneTwice() {
        RecAgencyCandidateConsent c = RecAgencyCandidateConsent.record(tenantUuid, candidateId, "SUBMISSION_TO_CLIENTS", "EMAIL", null,
                today, null, user, "Sam");
        when(consents.findByTenantAndId(tenantUuid, c.getId())).thenReturn(Optional.of(c));
        ConsentResponse r = service.withdrawConsent(tenant, c.getId(), "Candidate asked", user);
        assertThat(r.valid()).isFalse();
        assertThat(r.state()).isEqualTo("WITHDRAWN");
        refused(() -> service.withdrawConsent(tenant, c.getId(), "again", user), "CONSENT_ALREADY_WITHDRAWN");
    }

    @Test
    void listingShowsTheStateOfEachConsent() {
        candidateExists();
        RecAgencyCandidateConsent valid = RecAgencyCandidateConsent.record(tenantUuid, candidateId, "TALENT_DATABASE", "EMAIL", null, today, null, user, "Sam");
        RecAgencyCandidateConsent old = RecAgencyCandidateConsent.record(tenantUuid, candidateId, "TALENT_DATABASE", "EMAIL", null,
                today.minusMonths(30), today.minusMonths(6), user, "Sam");
        when(consents.findForCandidate(tenantUuid, candidateId)).thenReturn(List.of(valid, old));
        assertThat(service.listConsents(tenant, candidateId)).extracting(ConsentResponse::state).containsExactly("VALID", "EXPIRED");
    }

    // ── settings ────────────────────────────────────────────────────────────

    @Test
    void submissionSettingsAreSavedOnTheProfile() {
        RecAgencyProfile p = RecAgencyProfile.create(tenantUuid, "Acme Recruitment");
        when(profiles.findByTenantId(tenantUuid)).thenReturn(Optional.of(p));
        service.updateSubmissionRules(tenant, new SubmissionRulesRequest(true, false));
        assertThat(p.isRequireSubmissionConsent()).isTrue();
        assertThat(p.isRequireClientAgreement()).isFalse();
        verify(profiles).save(p);
    }

    @Test
    void settingsNeedAProfileFirst() {
        when(profiles.findByTenantId(tenantUuid)).thenReturn(Optional.empty());
        refused(() -> service.updateSubmissionRules(tenant, new SubmissionRulesRequest(true, true)), "PROFILE_REQUIRED");
    }
}
