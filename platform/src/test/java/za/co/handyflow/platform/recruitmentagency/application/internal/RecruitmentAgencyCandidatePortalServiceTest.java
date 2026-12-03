package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyApplication;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisition;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidateConsent;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecCandidatePortalGrant;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.CandidatePortalDtos.CandidateRegisterRequest;
import za.co.handyflow.platform.recruitmentagency.dto.CandidatePortalDtos.UpdateMyProfileRequest;
import za.co.handyflow.platform.shared.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/** The candidate portal only ever reaches the signed-in person's own record. */
class RecruitmentAgencyCandidatePortalServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();
    private RecCandidatePortalGrantRepository grants;
    private RecAgencyCandidateRepository candidates;
    private RecAgencyCandidateConsentRepository consents;
    private RecAgencyApplicationRepository applications;
    private RecAgencyRequisitionRepository requisitions;
    private EmailService emailService;
    private RecAgencyProfileRepository profiles;
    private RecruitmentAgencyComplianceService compliance;
    private PortalUserRepository users;
    private RecruitmentAgencyCandidatePortalService service;
    private RecAgencyCandidate candidate;
    private RecCandidatePortalGrant grant;

    @BeforeEach
    void setUp() {
        grants = mock(RecCandidatePortalGrantRepository.class);
        candidates = mock(RecAgencyCandidateRepository.class);
        consents = mock(RecAgencyCandidateConsentRepository.class);
        compliance = mock(RecruitmentAgencyComplianceService.class);
        users = mock(PortalUserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(any())).thenReturn("hash");
        PortalJwtService jwt = mock(PortalJwtService.class);
        when(jwt.generateToken(any(), any())).thenReturn("token");
        emailService = mock(EmailService.class);
        profiles = mock(RecAgencyProfileRepository.class);
        applications = mock(RecAgencyApplicationRepository.class);
        requisitions = mock(RecAgencyRequisitionRepository.class);
        service = new RecruitmentAgencyCandidatePortalService(grants, candidates, profiles,
                applications, requisitions, mock(RecAgencyPlacementRepository.class), consents, compliance,
                users, encoder, jwt, emailService);

        candidate = RecAgencyCandidate.create(tenant, "Sam Candidate", "sam@example.com", "082", "Clerk", "Acme", "excel", "REFERRAL");
        candidate.update("Sam Candidate", "sam@example.com", "082", "Clerk", "Acme", "excel", "agency note");
        grant = RecCandidatePortalGrant.createInvite(tenant, candidate.getId(), "sam@example.com", UUID.randomUUID());
        grant.acceptInvite(me);
        when(candidates.findByTenantAndId(tenant, candidate.getId())).thenReturn(Optional.of(candidate));
        when(grants.findActiveByIdForUser(grant.getId(), me)).thenReturn(Optional.of(grant));
    }

    @Test
    void someoneElsesGrantIsNotFound() {
        UUID stranger = UUID.randomUUID();
        when(grants.findActiveByIdForUser(grant.getId(), stranger)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.profile(stranger, grant.getId())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.consents(stranger, grant.getId())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void savingDetailsKeepsNameEmailAndTheAgencysNotes() {
        service.updateProfile(me, grant.getId(), new UpdateMyProfileRequest("083", "Manager", "Beta", "excel, sql"));
        assertThat(candidate.getFullName()).isEqualTo("Sam Candidate");
        assertThat(candidate.getEmail()).isEqualTo("sam@example.com");
        assertThat(candidate.getNotes()).isEqualTo("agency note");
        assertThat(candidate.getPhone()).isEqualTo("083");
        assertThat(candidate.getCurrentTitle()).isEqualTo("Manager");
    }

    @Test
    void aCandidateCannotWithdrawSomeoneElsesConsent() {
        RecAgencyCandidateConsent mine = RecAgencyCandidateConsent.record(tenant, candidate.getId(), "TALENT_DATABASE", "ONLINE", null,
                LocalDate.now(), null, me, "Sam");
        when(consents.findForCandidate(tenant, candidate.getId())).thenReturn(List.of(mine));
        assertThatThrownBy(() -> service.withdrawConsent(me, grant.getId(), UUID.randomUUID(), "x")).isInstanceOf(ResourceNotFoundException.class);
        verify(compliance, never()).withdrawConsent(any(), any(), any(), any());
    }

    @Test
    void withdrawingOwnConsentWorks() {
        RecAgencyCandidateConsent mine = RecAgencyCandidateConsent.record(tenant, candidate.getId(), "TALENT_DATABASE", "ONLINE", null,
                LocalDate.now(), null, me, "Sam");
        when(consents.findForCandidate(tenant, candidate.getId())).thenReturn(List.of(mine));
        service.withdrawConsent(me, grant.getId(), mine.getId(), "");
        verify(compliance).withdrawConsent(eq(TenantId.of(tenant)), eq(mine.getId()), anyString(), eq(me));
    }

    @Test
    void signingUpWithAnEmailThatAlreadyHasALoginSaysToLogInInstead() {
        RecCandidatePortalGrant fresh = RecCandidatePortalGrant.createInvite(tenant, candidate.getId(), "sam@example.com", UUID.randomUUID());
        when(grants.findByInviteToken(fresh.getInviteToken())).thenReturn(Optional.of(fresh));
        when(users.findByEmail("sam@example.com")).thenReturn(Optional.of(PortalUser.create("sam@example.com", "h", "Sam")));
        assertThatThrownBy(() -> service.register(new CandidateRegisterRequest(fresh.getInviteToken(), "password1", "Sam")))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", "ACCOUNT_EXISTS");
    }

    @Test
    void anInviteWorksOnce() {
        String token = "gone";
        when(grants.findByInviteToken(token)).thenReturn(Optional.of(grant)); // already accepted in setUp
        assertThatThrownBy(() -> service.register(new CandidateRegisterRequest(token, "password1", "Sam")))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", "INVITE_EXPIRED");
    }

    private RecAgencyRequisition openRole(boolean shown) {
        RecAgencyRequisition r = RecAgencyRequisition.create(tenant, UUID.randomUUID(), "REQ00001", "Accountant", "internal text", null, null,
                "Cape Town", "PERMANENT", null);
        r.setCandidateVisibility(shown, "A great job");
        when(requisitions.findByTenantAndId(tenant, r.getId())).thenReturn(Optional.of(r));
        return r;
    }

    private void giveTalentConsent() {
        RecAgencyCandidateConsent c = RecAgencyCandidateConsent.record(tenant, candidate.getId(), "TALENT_DATABASE", "ONLINE", null,
                LocalDate.now(), null, me, "Sam");
        when(consents.findForCandidate(tenant, candidate.getId())).thenReturn(List.of(c));
    }

    @Test
    void applyingCreatesAPortalApplication() {
        RecAgencyRequisition r = openRole(true);
        giveTalentConsent();
        var out = service.apply(me, grant.getId(), r.getId());
        assertThat(out.status()).isEqualTo("Under review");
        verify(applications).save(argThat(a -> "PORTAL".equals(a.getSource()) && a.getCandidateId().equals(candidate.getId())));
    }

    @Test
    void aRoleNotShownToCandidatesCannotBeAppliedFor() {
        RecAgencyRequisition r = openRole(false);
        giveTalentConsent();
        assertThatThrownBy(() -> service.apply(me, grant.getId(), r.getId()))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", "ROLE_NOT_AVAILABLE");
        verify(applications, never()).save(any());
    }

    @Test
    void applyingNeedsConsentToKeepTheirDetails() {
        RecAgencyRequisition r = openRole(true);
        when(consents.findForCandidate(tenant, candidate.getId())).thenReturn(List.of());
        assertThatThrownBy(() -> service.apply(me, grant.getId(), r.getId()))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", "CONSENT_REQUIRED");
    }

    @Test
    void applyingTwiceIsRefused() {
        RecAgencyRequisition r = openRole(true);
        giveTalentConsent();
        when(applications.existsByRequisitionIdAndCandidateId(r.getId(), candidate.getId())).thenReturn(true);
        assertThatThrownBy(() -> service.apply(me, grant.getId(), r.getId()))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", "ALREADY_APPLIED");
    }

    @Test
    void aCandidateCannotWithdrawSomeoneElsesApplication() {
        RecAgencyApplication other = RecAgencyApplication.create(tenant, UUID.randomUUID(), UUID.randomUUID(), "PORTAL", null);
        when(applications.findByTenantAndId(tenant, other.getId())).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service.withdrawApplication(me, grant.getId(), other.getId(), "x")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void withdrawingOwnApplicationMovesItToWithdrawn() {
        RecAgencyApplication mine = RecAgencyApplication.create(tenant, UUID.randomUUID(), candidate.getId(), "PORTAL", null);
        when(applications.findByTenantAndId(tenant, mine.getId())).thenReturn(Optional.of(mine));
        service.withdrawApplication(me, grant.getId(), mine.getId(), "Found another job");
        assertThat(mine.getStage()).isEqualTo("WITHDRAWN");
    }

    @Test
    void applyingEmailsTheAgencyAndTheCandidate() {
        za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyProfile profile =
                za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyProfile.create(tenant, "Acme Recruiting");
        profile.update("Acme Recruiting", null, "desk@acme.test", null, null, null, null);
        when(profiles.findByTenantId(tenant)).thenReturn(Optional.of(profile));
        RecAgencyRequisition r = openRole(true);
        giveTalentConsent();
        service.apply(me, grant.getId(), r.getId());
        verify(emailService).send(eq("desk@acme.test"), anyString(), anyString());
        verify(emailService).send(eq("sam@example.com"), anyString(), anyString());
    }

    @Test
    void aMailFailureDoesNotUndoTheApplication() {
        RecAgencyRequisition r = openRole(true);
        giveTalentConsent();
        when(profiles.findByTenantId(tenant)).thenThrow(new RuntimeException("mail down"));
        var out = service.apply(me, grant.getId(), r.getId());
        assertThat(out.status()).isEqualTo("Under review");
        verify(applications).save(any());
    }

    @Test
    void aCandidateCanKeepTheirOwnLocationNoticeAndRightToWorkUpToDate() {
        service.updateProfile(me, grant.getId(), new UpdateMyProfileRequest("083", "Manager", "Beta", "excel, sql", "Ten years in logistics",
                "Pretoria", "gauteng", true, "TWO_WEEKS", new java.math.BigDecimal("42000"), "WORK_PERMIT", LocalDate.now().plusMonths(8),
                "BCom Honours", 10, "https://linkedin.com/in/sam"));
        assertThat(candidate.getCity()).isEqualTo("Pretoria");
        assertThat(candidate.getProvince()).isEqualTo("Gauteng");
        assertThat(candidate.isWillingToRelocate()).isTrue();
        assertThat(candidate.getNoticePeriod()).isEqualTo("TWO_WEEKS");
        assertThat(candidate.getWorkAuthorisation()).isEqualTo("WORK_PERMIT");
        assertThat(candidate.getWorkPermitExpiresOn()).isNotNull();
        assertThat(candidate.getHighestQualification()).isEqualTo("BCom Honours");
        assertThat(candidate.getYearsExperience()).isEqualTo(10);
        assertThat(candidate.getNotes()).isEqualTo("agency note");
        assertThat(candidate.getFullName()).isEqualTo("Sam Candidate");
    }

    @Test
    void aNoticePeriodNotOnTheListOrAScriptLinkIsRefusedAndNothingChanges() {
        assertThatThrownBy(() -> service.updateProfile(me, grant.getId(), new UpdateMyProfileRequest("083", null, null, null, null, null, null, false,
                "WHENEVER", null, null, null, null, null, null))).isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class);
        assertThatThrownBy(() -> service.updateProfile(me, grant.getId(), new UpdateMyProfileRequest("083", null, null, null, null, null, null, false,
                null, null, null, null, null, null, "javascript:alert(1)"))).isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class);
        assertThat(candidate.getPhone()).isNotEqualTo("083");
    }

    @Test
    void aPermitDateWithoutAPermitIsRefused() {
        assertThatThrownBy(() -> service.updateProfile(me, grant.getId(), new UpdateMyProfileRequest("083", null, null, null, null, null, null, false,
                null, null, "SA_CITIZEN", LocalDate.now().plusMonths(2), null, null, null))).isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class);
    }
}
