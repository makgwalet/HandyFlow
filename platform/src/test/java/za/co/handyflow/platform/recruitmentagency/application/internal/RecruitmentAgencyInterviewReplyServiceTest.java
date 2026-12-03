package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.PublicInterview;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecruitmentAgencyInterviewReplyServiceTest {

    private final UUID tenant = UUID.randomUUID(), roleId = UUID.randomUUID(), candidateId = UUID.randomUUID();
    private RecAgencyInterviewRepository interviews;
    private RecAgencyCandidateMessageRepository messages;
    private EmailService email;
    private RecAgencyCandidate candidate;
    private RecAgencyInterview interview;
    private RecruitmentAgencyInterviewReplyService service;
    private String token;

    @BeforeEach
    void setUp() {
        interviews = mock(RecAgencyInterviewRepository.class);
        RecAgencyCandidateRepository candidates = mock(RecAgencyCandidateRepository.class);
        RecAgencyRequisitionRepository requisitions = mock(RecAgencyRequisitionRepository.class);
        messages = mock(RecAgencyCandidateMessageRepository.class);
        RecAgencyProfileRepository profiles = mock(RecAgencyProfileRepository.class);
        email = mock(EmailService.class);
        service = new RecruitmentAgencyInterviewReplyService(interviews, candidates, requisitions, messages, profiles, email);

        interview = RecAgencyInterview.book(tenant, roleId, candidateId, 1, "VIDEO", Instant.now().plus(Duration.ofDays(1)), 60, "https://meet.example/x", "Sam", null, null);
        token = interview.ensureResponseToken();
        when(interviews.findByResponseToken(token)).thenReturn(Optional.of(interview));
        candidate = mock(RecAgencyCandidate.class);
        when(candidate.getId()).thenReturn(candidateId);
        when(candidate.getFullName()).thenReturn("Jane Mokoena");
        when(candidate.getStatus()).thenReturn("ACTIVE");
        when(candidates.findByTenantAndId(tenant, candidateId)).thenReturn(Optional.of(candidate));
        RecAgencyRequisition role = mock(RecAgencyRequisition.class);
        when(role.getTitle()).thenReturn("Fleet Manager");
        when(requisitions.findByTenantAndId(tenant, roleId)).thenReturn(Optional.of(role));
        RecAgencyProfile agency = mock(RecAgencyProfile.class);
        when(agency.getAgencyName()).thenReturn("Vuka Recruitment");
        when(agency.getEmail()).thenReturn("hello@vuka.example");
        when(profiles.findByTenantId(tenant)).thenReturn(Optional.of(agency));
    }

    @Test
    void theLinkShowsTheCandidateTheirOwnInterviewAndChangesNothing() {
        PublicInterview v = service.view(token);
        assertThat(v.candidateFirstName()).isEqualTo("Jane");
        assertThat(v.roleTitle()).isEqualTo("Fleet Manager");
        assertThat(v.agencyName()).isEqualTo("Vuka Recruitment");
        assertThat(v.canAnswer()).isTrue();
        assertThat(v.response()).isNull();
        assertThat(interview.getCandidateResponse()).isNull();
        verify(messages, never()).save(any());
    }

    @Test
    void confirmingIsRecordedAndNotedInTheLogWithoutEmailingTheAgency() throws Exception {
        PublicInterview v = service.answer(token, "CONFIRMED", null);
        assertThat(v.response()).isEqualTo("CONFIRMED");
        ArgumentCaptor<RecAgencyCandidateMessage> logged = ArgumentCaptor.forClass(RecAgencyCandidateMessage.class);
        verify(messages).save(logged.capture());
        assertThat(logged.getValue().getDirection()).isEqualTo("RECEIVED");
        assertThat(logged.getValue().getSummary()).startsWith("Candidate confirmed the interview for Fleet Manager");
        verify(email, never()).sendMessageNow(any());
    }

    @Test
    void decliningEmailsTheAgencyButLeavesTheInterviewBooked() throws Exception {
        service.answer(token, "DECLINED", "Cannot get off work");
        assertThat(interview.getCandidateResponse()).isEqualTo("DECLINED");
        assertThat(interview.getStatus()).isEqualTo("SCHEDULED");
        ArgumentCaptor<EmailService.Outgoing> sent = ArgumentCaptor.forClass(EmailService.Outgoing.class);
        verify(email).sendMessageNow(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo("hello@vuka.example");
        assertThat(sent.getValue().subject()).contains("Jane Mokoena").contains("Fleet Manager");
        assertThat(sent.getValue().text()).contains("Cannot get off work");
    }

    @Test
    void aFailedNoticeDoesNotLoseTheAnswer() throws Exception {
        doThrow(new RuntimeException("smtp down")).when(email).sendMessageNow(any());
        PublicInterview v = service.answer(token, "DECLINED", null);
        assertThat(v.response()).isEqualTo("DECLINED");
    }

    @Test
    void anUnknownOrMalformedLinkAndAnErasedCandidateAllLookTheSame() {
        assertThatThrownBy(() -> service.view("short")).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service.view("x".repeat(43))).isInstanceOf(HandyFlowException.class);
        when(candidate.getStatus()).thenReturn("ERASED");
        assertThatThrownBy(() -> service.view(token)).isInstanceOf(HandyFlowException.class).hasMessageContaining("not valid");
        assertThatThrownBy(() -> service.answer(token, "CONFIRMED", null)).isInstanceOf(HandyFlowException.class);
    }

    @Test
    void aClosedInterviewCannotBeAnswered() {
        interview.finish("CANCELLED", null);
        assertThat(service.view(token).canAnswer()).isFalse();
        assertThatThrownBy(() -> service.answer(token, "CONFIRMED", null)).isInstanceOf(HandyFlowException.class);
        verify(messages, never()).save(any());
    }

    @Test
    void theLinkIsBuiltFromTheAppAddress() {
        assertThat(RecruitmentAgencyInterviewReplyService.replyUrl("https://app.example///", "abc")).isEqualTo("https://app.example/interview-reply/abc");
        assertThat(RecruitmentAgencyInterviewReplyService.replyUrl("", "abc")).isNull();
        assertThat(RecruitmentAgencyInterviewReplyService.replyUrl(null, "abc")).isNull();
    }
}
