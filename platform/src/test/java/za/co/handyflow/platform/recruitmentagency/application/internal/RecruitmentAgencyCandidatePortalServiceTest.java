package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import static org.mockito.Mockito.*;

/** The candidate portal only ever reaches the signed-in person's own record. */
class RecruitmentAgencyCandidatePortalServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();
    private RecCandidatePortalGrantRepository grants;
    private RecAgencyCandidateRepository candidates;
    private RecAgencyCandidateConsentRepository consents;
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
        service = new RecruitmentAgencyCandidatePortalService(grants, candidates, mock(RecAgencyProfileRepository.class),
                mock(RecAgencyApplicationRepository.class), mock(RecAgencyRequisitionRepository.class), consents, compliance,
                users, encoder, jwt, mock(EmailService.class));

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
}
