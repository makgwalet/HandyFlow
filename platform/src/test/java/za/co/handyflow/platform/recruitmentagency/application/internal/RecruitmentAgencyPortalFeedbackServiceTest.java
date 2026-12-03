package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.FeedbackDtos.*;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalUserRepository;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** A client gives feedback only on candidates put forward to it, in the grant's tenant, and the agency is told. */
class RecruitmentAgencyPortalFeedbackServiceTest {

    private final UUID user = UUID.randomUUID(), tenant = UUID.randomUUID(), clientId = UUID.randomUUID(), roleId = UUID.randomUUID(), candidateId = UUID.randomUUID();
    private RecPortalAccessGrantRepository grants;
    private RecAgencyPlacementRepository placements;
    private RecAgencyClientFeedbackRepository feedback;
    private RecAgencyCandidate candidate;
    private RecAgencyPlacement mine, other;
    private EmailService email;
    private RecruitmentAgencyPortalFeedbackService service;

    @BeforeEach
    void setUp() {
        grants = mock(RecPortalAccessGrantRepository.class);
        placements = mock(RecAgencyPlacementRepository.class);
        feedback = mock(RecAgencyClientFeedbackRepository.class);
        RecAgencyCandidateRepository candidates = mock(RecAgencyCandidateRepository.class);
        RecAgencyRequisitionRepository requisitions = mock(RecAgencyRequisitionRepository.class);
        RecAgencyProfileRepository profiles = mock(RecAgencyProfileRepository.class);
        PortalUserRepository portalUsers = mock(PortalUserRepository.class);
        email = mock(EmailService.class);
        service = new RecruitmentAgencyPortalFeedbackService(grants, placements, feedback, candidates, requisitions, profiles, portalUsers, email);

        RecPortalAccessGrant grant = mock(RecPortalAccessGrant.class);
        when(grant.getTenantId()).thenReturn(tenant);
        when(grant.getInviteEmail()).thenReturn("pat@client.co.za");
        when(grants.findActiveGrant(user, clientId)).thenReturn(Optional.of(grant));
        mine = RecAgencyPlacement.create(tenant, roleId, candidateId, clientId);
        other = RecAgencyPlacement.create(tenant, roleId, candidateId, UUID.randomUUID());
        when(placements.findByTenantAndId(tenant, mine.getId())).thenReturn(Optional.of(mine));
        when(placements.findByTenantAndId(tenant, other.getId())).thenReturn(Optional.of(other));
        candidate = mock(RecAgencyCandidate.class);
        when(candidate.getFullName()).thenReturn("Jane Mokoena");
        when(candidate.getStatus()).thenReturn("ACTIVE");
        when(candidates.findByTenantAndId(tenant, candidateId)).thenReturn(Optional.of(candidate));
        RecAgencyRequisition role = mock(RecAgencyRequisition.class);
        when(role.getTitle()).thenReturn("Fleet Manager");
        when(requisitions.findByTenantAndId(tenant, roleId)).thenReturn(Optional.of(role));
        RecAgencyProfile agency = mock(RecAgencyProfile.class);
        when(agency.getEmail()).thenReturn("hello@vuka.example");
        when(profiles.findByTenantId(tenant)).thenReturn(Optional.of(agency));
        when(portalUsers.findById(user)).thenReturn(Optional.empty());
    }

    @Test
    void feedbackIsSavedAgainstTheClientsContactAndTheAgencyIsEmailed() throws Exception {
        PortalFeedback r = service.give(user, clientId, mine.getId(), new PortalFeedbackRequest("PROCEED", 5, "Keen to meet again"));
        assertThat(r.verdict()).isEqualTo("PROCEED");
        assertThat(r.givenByName()).isEqualTo("pat@client.co.za");
        ArgumentCaptor<RecAgencyClientFeedback> saved = ArgumentCaptor.forClass(RecAgencyClientFeedback.class);
        verify(feedback).save(saved.capture());
        assertThat(saved.getValue().getSource()).isEqualTo("CLIENT_PORTAL");
        assertThat(saved.getValue().getPortalUserId()).isEqualTo(user);
        ArgumentCaptor<EmailService.Outgoing> sent = ArgumentCaptor.forClass(EmailService.Outgoing.class);
        verify(email).sendMessageNow(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo("hello@vuka.example");
        assertThat(sent.getValue().text()).contains("wants to proceed with Jane Mokoena for Fleet Manager").contains("Keen to meet again");
    }

    @Test
    void aFailedEmailDoesNotLoseTheFeedback() throws Exception {
        doThrow(new RuntimeException("smtp down")).when(email).sendMessageNow(any());
        assertThat(service.give(user, clientId, mine.getId(), new PortalFeedbackRequest("HOLD", null, null)).verdict()).isEqualTo("HOLD");
        verify(feedback).save(any(RecAgencyClientFeedback.class));
    }

    @Test
    void aCandidateOfAnotherClientLooksLikeItDoesNotExist() {
        assertThatThrownBy(() -> service.give(user, clientId, other.getId(), new PortalFeedbackRequest("PROCEED", null, null)))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("not found");
        assertThatThrownBy(() -> service.give(user, clientId, UUID.randomUUID(), new PortalFeedbackRequest("PROCEED", null, null))).isInstanceOf(HandyFlowException.class);
        verify(feedback, never()).save(any());
    }

    @Test
    void anErasedCandidateCannotBeCommentedOn() {
        when(candidate.getStatus()).thenReturn("ERASED");
        assertThatThrownBy(() -> service.give(user, clientId, mine.getId(), new PortalFeedbackRequest("PROCEED", null, null))).isInstanceOf(HandyFlowException.class);
    }

    @Test
    void anInvalidAnswerIsRefusedAndWithoutAGrantNothingIsReachable() {
        assertThatThrownBy(() -> service.give(user, clientId, mine.getId(), new PortalFeedbackRequest("REJECT", null, null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.give(user, clientId, mine.getId(), null)).isInstanceOf(IllegalArgumentException.class);
        UUID stranger = UUID.randomUUID();
        when(grants.findActiveGrant(stranger, clientId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.give(stranger, clientId, mine.getId(), new PortalFeedbackRequest("PROCEED", null, null))).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service.mine(stranger, clientId)).isInstanceOf(HandyFlowException.class);
        verify(feedback, never()).save(any());
    }
}
