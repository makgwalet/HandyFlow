package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.FeedbackDtos.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecruitmentAgencyFeedbackServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID candidateId = UUID.randomUUID(), roleId = UUID.randomUUID(), clientId = UUID.randomUUID();
    private RecAgencyClientFeedbackRepository feedback;
    private RecAgencyPlacementRepository placements;
    private RecAgencyCandidateRepository candidates;
    private RecAgencyInterviewRepository interviews;
    private RecAgencyCandidate candidate;
    private RecAgencyPlacement placement;
    private RecruitmentAgencyFeedbackService service;

    @BeforeEach
    void setUp() {
        feedback = mock(RecAgencyClientFeedbackRepository.class);
        placements = mock(RecAgencyPlacementRepository.class);
        candidates = mock(RecAgencyCandidateRepository.class);
        RecAgencyRequisitionRepository requisitions = mock(RecAgencyRequisitionRepository.class);
        RecAgencyClientRepository clients = mock(RecAgencyClientRepository.class);
        interviews = mock(RecAgencyInterviewRepository.class);
        service = new RecruitmentAgencyFeedbackService(feedback, placements, candidates, requisitions, clients, interviews);
        candidate = mock(RecAgencyCandidate.class);
        when(candidate.getStatus()).thenReturn("ACTIVE");
        when(candidates.findByTenantAndId(tenant.getValue(), candidateId)).thenReturn(Optional.of(candidate));
        placement = RecAgencyPlacement.create(tenant.getValue(), roleId, candidateId, clientId);
        when(placements.findByTenantAndId(tenant.getValue(), placement.getId())).thenReturn(Optional.of(placement));
        RecAgencyRequisition role = mock(RecAgencyRequisition.class);
        when(role.getId()).thenReturn(roleId);
        when(role.getTitle()).thenReturn("Fleet Manager");
        when(requisitions.findByTenantAndId(tenant.getValue(), roleId)).thenReturn(Optional.of(role));
        when(requisitions.findAllForTenant(tenant.getValue())).thenReturn(List.of(role));
        RecAgencyClient client = mock(RecAgencyClient.class);
        when(client.getId()).thenReturn(clientId);
        when(client.getTradingName()).thenReturn("Acme Logistics");
        when(clients.findById(clientId)).thenReturn(Optional.of(client));
        when(clients.findAllForTenant(tenant.getValue())).thenReturn(List.of(client));
    }

    @Test
    void whatAClientSaidIsRecordedAgainstThePlacementWithWhoRecordedIt() {
        FeedbackResponse r = service.record(tenant, candidateId, new RecordFeedbackRequest(placement.getId(), null, "PROCEED", 5, "Loved them", "Pat Naidoo"), "Thandi");
        assertThat(r.verdict()).isEqualTo("PROCEED");
        assertThat(r.source()).isEqualTo("RECRUITER");
        assertThat(r.recordedByName()).isEqualTo("Thandi");
        assertThat(r.givenByName()).isEqualTo("Pat Naidoo");
        assertThat(r.roleTitle()).isEqualTo("Fleet Manager");
        assertThat(r.clientName()).isEqualTo("Acme Logistics");
        verify(feedback).save(any(RecAgencyClientFeedback.class));
    }

    @Test
    void aPlacementOfAnotherCandidateIsNotFound() {
        RecAgencyPlacement other = RecAgencyPlacement.create(tenant.getValue(), roleId, UUID.randomUUID(), clientId);
        when(placements.findByTenantAndId(tenant.getValue(), other.getId())).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service.record(tenant, candidateId, new RecordFeedbackRequest(other.getId(), null, "HOLD", null, null, "Pat"), null))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.record(tenant, candidateId, new RecordFeedbackRequest(null, null, "HOLD", null, null, "Pat"), null))
                .isInstanceOf(IllegalArgumentException.class);
        verify(feedback, never()).save(any());
    }

    @Test
    void anInterviewMustBeThisCandidatesOnThisRole() {
        RecAgencyInterview wrongRole = RecAgencyInterview.book(tenant.getValue(), UUID.randomUUID(), candidateId, 1, "VIDEO", Instant.now().plus(Duration.ofDays(1)), 60, null, null, null, null);
        when(interviews.findByTenantAndId(tenant.getValue(), wrongRole.getId())).thenReturn(Optional.of(wrongRole));
        assertThatThrownBy(() -> service.record(tenant, candidateId, new RecordFeedbackRequest(placement.getId(), wrongRole.getId(), "HOLD", null, null, "Pat"), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not for this candidate");
        RecAgencyInterview right = RecAgencyInterview.book(tenant.getValue(), roleId, candidateId, 1, "VIDEO", Instant.now().plus(Duration.ofDays(1)), 60, null, null, null, null);
        when(interviews.findByTenantAndId(tenant.getValue(), right.getId())).thenReturn(Optional.of(right));
        assertThat(service.record(tenant, candidateId, new RecordFeedbackRequest(placement.getId(), right.getId(), "HOLD", null, null, "Pat"), null).interviewId()).isEqualTo(right.getId());
    }

    @Test
    void anErasedCandidateGetsNoFeedbackAndErasureClearsWhatWasSaid() {
        var f = RecAgencyClientFeedback.record(placement, null, RecAgencyClientFeedbackRules.check("REJECT", 2, "Private view", "Pat"), "RECRUITER", "Thandi", null);
        when(feedback.findForCandidate(tenant.getValue(), candidateId)).thenReturn(List.of(f));
        assertThat(service.eraseFor(tenant, candidateId)).isEqualTo(1);
        assertThat(f.getComment()).isNull();
        assertThat(f.getRating()).isNull();
        assertThat(f.getVerdict()).isEqualTo("REJECT");
        when(candidate.getStatus()).thenReturn("ERASED");
        assertThatThrownBy(() -> service.record(tenant, candidateId, new RecordFeedbackRequest(placement.getId(), null, "HOLD", null, null, "Pat"), null))
                .isInstanceOf(IllegalStateException.class);
    }
}
