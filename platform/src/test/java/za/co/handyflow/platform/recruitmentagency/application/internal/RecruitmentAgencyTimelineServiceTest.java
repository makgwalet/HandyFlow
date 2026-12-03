package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.TimelineDtos.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class RecruitmentAgencyTimelineServiceTest {

    private final UUID tenantUuid = UUID.randomUUID();
    private final TenantId tenant = TenantId.of(tenantUuid);
    private final UUID candidateId = UUID.randomUUID(), roleId = UUID.randomUUID(), clientId = UUID.randomUUID();

    @Test
    void everythingThatHappenedIsInOneListNewestFirst() {
        var candidates = mock(RecAgencyCandidateRepository.class);
        var applications = mock(RecAgencyApplicationRepository.class);
        var placements = mock(RecAgencyPlacementRepository.class);
        var history = mock(RecAgencyPlacementStageHistoryRepository.class);
        var interviews = mock(RecAgencyInterviewRepository.class);
        var assessments = mock(RecAgencyAssessmentRepository.class);
        var messages = mock(RecAgencyCandidateMessageRepository.class);
        var feedback = mock(RecAgencyClientFeedbackRepository.class);
        var requisitions = mock(RecAgencyRequisitionRepository.class);
        var clients = mock(RecAgencyClientRepository.class);
        var service = new RecruitmentAgencyTimelineService(candidates, applications, placements, history, interviews, assessments, messages, feedback, requisitions, clients);

        RecAgencyCandidate candidate = mock(RecAgencyCandidate.class);
        when(candidate.getCreatedAt()).thenReturn(Instant.parse("2026-01-01T08:00:00Z"));
        when(candidates.findByTenantAndId(tenantUuid, candidateId)).thenReturn(Optional.of(candidate));
        RecAgencyRequisition role = mock(RecAgencyRequisition.class);
        when(role.getId()).thenReturn(roleId);
        when(role.getTitle()).thenReturn("Fleet Manager");
        when(requisitions.findAllForTenant(tenantUuid)).thenReturn(List.of(role));
        RecAgencyClient client = mock(RecAgencyClient.class);
        when(client.getId()).thenReturn(clientId);
        when(client.getTradingName()).thenReturn("Acme");
        when(clients.findAllForTenant(tenantUuid)).thenReturn(List.of(client));

        RecAgencyPlacement placement = RecAgencyPlacement.create(tenantUuid, roleId, candidateId, clientId);
        when(placements.findByCandidate(candidateId)).thenReturn(List.of(placement));
        RecAgencyPlacementStageHistory h = RecAgencyPlacementStageHistory.record(placement.getId(), null, "SUBMITTED", null, null);
        when(history.findForPlacements(anyCollection())).thenReturn(List.of(h));

        RecAgencyAssessment assessment = mock(RecAgencyAssessment.class);
        when(assessment.getAssessedOn()).thenReturn(LocalDate.of(2026, 2, 1));
        when(assessment.getTitle()).thenReturn("Typing test");
        when(assessment.getStatus()).thenReturn("COMPLETED");
        when(assessment.getResult()).thenReturn("PASS");
        when(assessments.findForCandidate(tenantUuid, candidateId)).thenReturn(List.of(assessment));

        RecAgencyCandidateMessage message = mock(RecAgencyCandidateMessage.class);
        when(message.getOccurredAt()).thenReturn(Instant.parse("2026-01-15T08:00:00Z"));
        when(message.getChannel()).thenReturn("PHONE");
        when(message.getDirection()).thenReturn("OUT");
        when(message.getSummary()).thenReturn("Rang to check availability");
        when(messages.findForCandidate(tenantUuid, candidateId)).thenReturn(List.of(message));

        TimelineResponse r = service.forCandidate(tenant, candidateId);

        assertThat(r.events()).extracting(TimelineEvent::kind).contains("CANDIDATE", "PLACEMENT", "ASSESSMENT", "MESSAGE");
        assertThat(r.events()).extracting(TimelineEvent::title).contains("Added to the agency", "Put forward to Acme, Fleet Manager", "Typing test (pass)", "phone to the candidate");
        assertThat(r.events().get(r.events().size() - 1).title()).isEqualTo("Added to the agency");
        for (int i = 1; i < r.events().size(); i++) assertThat(r.events().get(i - 1).at()).isAfterOrEqualTo(r.events().get(i).at());
        assertThat(r.total()).isEqualTo(r.events().size());
    }

    @Test
    void aCandidateOfAnotherAgencyIsNotFound() {
        var candidates = mock(RecAgencyCandidateRepository.class);
        when(candidates.findByTenantAndId(tenantUuid, candidateId)).thenReturn(Optional.empty());
        var service = new RecruitmentAgencyTimelineService(candidates, mock(RecAgencyApplicationRepository.class), mock(RecAgencyPlacementRepository.class),
                mock(RecAgencyPlacementStageHistoryRepository.class), mock(RecAgencyInterviewRepository.class), mock(RecAgencyAssessmentRepository.class),
                mock(RecAgencyCandidateMessageRepository.class), mock(RecAgencyClientFeedbackRepository.class), mock(RecAgencyRequisitionRepository.class), mock(RecAgencyClientRepository.class));
        assertThatThrownBy(() -> service.forCandidate(tenant, candidateId)).isInstanceOf(ResourceNotFoundException.class);
    }
}
