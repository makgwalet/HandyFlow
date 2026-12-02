package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterview;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisition;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.*;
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

class RecruitmentAgencyInterviewServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID roleId = UUID.randomUUID();
    private final UUID candidateId = UUID.randomUUID();
    private RecAgencyInterviewRepository interviews;
    private RecAgencyCandidateMessageRepository messages;
    private RecAgencyRequisitionRepository requisitions;
    private RecAgencyCandidateRepository candidates;
    private RecAgencyApplicationRepository applications;
    private RecAgencyPlacementRepository placements;
    private RecAgencyCandidate candidate;
    private RecruitmentAgencyInterviewService service;

    @BeforeEach
    void setUp() {
        interviews = mock(RecAgencyInterviewRepository.class);
        messages = mock(RecAgencyCandidateMessageRepository.class);
        requisitions = mock(RecAgencyRequisitionRepository.class);
        candidates = mock(RecAgencyCandidateRepository.class);
        applications = mock(RecAgencyApplicationRepository.class);
        placements = mock(RecAgencyPlacementRepository.class);
        service = new RecruitmentAgencyInterviewService(interviews, messages, requisitions, candidates, applications, placements);

        RecAgencyRequisition role = mock(RecAgencyRequisition.class);
        when(role.getId()).thenReturn(roleId);
        when(role.getTitle()).thenReturn("Fleet Manager");
        when(requisitions.findByTenantAndId(tenant.getValue(), roleId)).thenReturn(Optional.of(role));
        when(requisitions.findAllForTenant(tenant.getValue())).thenReturn(List.of(role));
        candidate = mock(RecAgencyCandidate.class);
        when(candidate.getFullName()).thenReturn("Jane Mokoena");
        when(candidate.getStatus()).thenReturn("ACTIVE");
        when(candidates.findByTenantAndId(tenant.getValue(), candidateId)).thenReturn(Optional.of(candidate));
        when(applications.existsByRequisitionIdAndCandidateId(roleId, candidateId)).thenReturn(true);
    }

    private BookInterviewRequest request(Instant at) {
        return new BookInterviewRequest(candidateId, 1, "VIDEO", at, 60, "https://meet.example/x", "Sam");
    }

    @Test
    void aCandidateOnTheRoleCanBeBooked() {
        BookedInterview b = service.book(tenant, roleId, request(Instant.now().plus(Duration.ofDays(1))), null, "Thandi");
        assertThat(b.interview().candidateName()).isEqualTo("Jane Mokoena");
        assertThat(b.interview().roleTitle()).isEqualTo("Fleet Manager");
        assertThat(b.interview().status()).isEqualTo("SCHEDULED");
        assertThat(b.clashes()).isEmpty();
        verify(interviews).save(any(RecAgencyInterview.class));
    }

    @Test
    void aCandidateNotOnTheRoleCannotBeBooked() {
        when(applications.existsByRequisitionIdAndCandidateId(roleId, candidateId)).thenReturn(false);
        when(placements.existsByRequisitionIdAndCandidateId(roleId, candidateId)).thenReturn(false);
        assertThatThrownBy(() -> service.book(tenant, roleId, request(Instant.now().plus(Duration.ofDays(1))), null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Add the candidate");
        verify(interviews, never()).save(any());
    }

    @Test
    void aCandidateWhoMustNotBeContactedCannotBeBooked() {
        when(candidate.getStatus()).thenReturn("DO_NOT_CONTACT");
        assertThatThrownBy(() -> service.book(tenant, roleId, request(Instant.now().plus(Duration.ofDays(1))), null, null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aTimeThatHasPassedIsRefused() {
        assertThatThrownBy(() -> service.book(tenant, roleId, request(Instant.now().minus(Duration.ofDays(1))), null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anOverlappingInterviewIsWarnedAboutButStillBooked() {
        Instant at = Instant.now().plus(Duration.ofDays(1));
        RecAgencyInterview other = RecAgencyInterview.book(tenant.getValue(), roleId, candidateId, 1, "PHONE", at.plus(Duration.ofMinutes(30)), 60, null, null, null, null);
        when(interviews.findNear(any(), any(), any(), any())).thenReturn(List.of(other));
        BookedInterview b = service.book(tenant, roleId, request(at), null, null);
        assertThat(b.clashes()).hasSize(1);
        verify(interviews).save(any(RecAgencyInterview.class));
    }

    @Test
    void backToBackInterviewsDoNotClash() {
        Instant at = Instant.now().plus(Duration.ofDays(1));
        RecAgencyInterview other = RecAgencyInterview.book(tenant.getValue(), roleId, candidateId, 1, "PHONE", at.plus(Duration.ofMinutes(60)), 60, null, null, null, null);
        when(interviews.findNear(any(), any(), any(), any())).thenReturn(List.of(other));
        assertThat(service.book(tenant, roleId, request(at), null, null).clashes()).isEmpty();
    }

    @Test
    void anInterviewOfAnotherCompanyIsNotFound() {
        UUID id = UUID.randomUUID();
        when(interviews.findByTenantAndId(tenant.getValue(), id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.finish(tenant, id, "DONE", null)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void upcomingNeverLooksFurtherThanNinetyDays() {
        service.upcoming(tenant, 5000);
        org.mockito.ArgumentCaptor<Instant> until = org.mockito.ArgumentCaptor.forClass(Instant.class);
        verify(interviews).findBooked(any(), any(), until.capture());
        assertThat(until.getValue()).isBefore(Instant.now().plus(Duration.ofDays(91)));
    }

    @Test
    void aMessageCannotBeLoggedAgainstAnErasedCandidate() {
        when(candidate.getStatus()).thenReturn("ERASED");
        assertThatThrownBy(() -> service.logMessage(tenant, candidateId, new LogMessageRequest(null, "EMAIL", "SENT", "Hello", null), null, null))
                .isInstanceOf(IllegalStateException.class);
        verify(messages, never()).save(any());
    }

    @Test
    void aMessageIsSavedAndShownWithItsRole() {
        MessageResponse m = service.logMessage(tenant, candidateId, new LogMessageRequest(roleId, "phone", "received", "Confirmed she can attend", null), null, "Thandi");
        assertThat(m.channel()).isEqualTo("PHONE");
        assertThat(m.roleTitle()).isEqualTo("Fleet Manager");
        verify(messages).save(any());
    }
}
