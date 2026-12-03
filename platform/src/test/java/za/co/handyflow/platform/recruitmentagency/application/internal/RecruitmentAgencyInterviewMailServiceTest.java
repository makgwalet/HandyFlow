package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewInvite.Kind;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.InviteResult;
import za.co.handyflow.platform.shared.EmailService;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecruitmentAgencyInterviewMailServiceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID roleId = UUID.randomUUID();
    private final UUID candidateId = UUID.randomUUID();
    private RecAgencyInterviewRepository interviews;
    private RecAgencyCandidateRepository candidates;
    private RecAgencyCandidateMessageRepository messages;
    private EmailService email;
    private RecAgencyCandidate candidate;
    private RecAgencyInterview interview;
    private RecruitmentAgencyInterviewMailService service;

    @BeforeEach
    void setUp() {
        interviews = mock(RecAgencyInterviewRepository.class);
        candidates = mock(RecAgencyCandidateRepository.class);
        RecAgencyRequisitionRepository requisitions = mock(RecAgencyRequisitionRepository.class);
        messages = mock(RecAgencyCandidateMessageRepository.class);
        RecAgencyProfileRepository profiles = mock(RecAgencyProfileRepository.class);
        email = mock(EmailService.class);
        service = new RecruitmentAgencyInterviewMailService(interviews, candidates, requisitions, messages, profiles, email);

        interview = RecAgencyInterview.book(tenant, roleId, candidateId, 1, "VIDEO", Instant.now().plus(Duration.ofDays(1)), 60, "https://meet.example/x", "Sam", null, null);
        when(interviews.findByTenantAndId(tenant, interview.getId())).thenReturn(Optional.of(interview));
        candidate = mock(RecAgencyCandidate.class);
        when(candidate.getId()).thenReturn(candidateId);
        when(candidate.getFullName()).thenReturn("Jane Mokoena");
        when(candidate.getEmail()).thenReturn("jane@example.com");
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
    void anInviteIsEmailedWithACalendarFileMarkedAsSentAndNotedInTheLog() throws Exception {
        InviteResult r = service.send(tenant, interview.getId(), Kind.INVITE, null, "Thandi");
        assertThat(r.sent()).isTrue();
        assertThat(interview.getInviteSentAt()).isNotNull();
        assertThat(interview.getInviteSequence()).isEqualTo(1);

        ArgumentCaptor<EmailService.Outgoing> sent = ArgumentCaptor.forClass(EmailService.Outgoing.class);
        verify(email).sendMessageNow(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo("jane@example.com");
        assertThat(sent.getValue().fromName()).isEqualTo("Vuka Recruitment");
        assertThat(sent.getValue().replyTo()).isEqualTo("hello@vuka.example");
        assertThat(sent.getValue().attachments()).hasSize(1);
        assertThat(sent.getValue().attachments().get(0).contentType()).contains("text/calendar").contains("method=REQUEST");

        ArgumentCaptor<RecAgencyCandidateMessage> logged = ArgumentCaptor.forClass(RecAgencyCandidateMessage.class);
        verify(messages).save(logged.capture());
        assertThat(logged.getValue().getChannel()).isEqualTo("EMAIL");
        assertThat(logged.getValue().getDirection()).isEqualTo("SENT");
        assertThat(logged.getValue().getSummary()).startsWith("Interview invitation emailed for Fleet Manager");
    }

    @Test
    void aCandidateWithNoEmailIsToldNothingAndTheReasonIsGiven() throws Exception {
        when(candidate.getEmail()).thenReturn(" ");
        InviteResult r = service.send(tenant, interview.getId(), Kind.INVITE, null, null);
        assertThat(r.sent()).isFalse();
        assertThat(r.note()).contains("No email address");
        assertThat(interview.getInviteSentAt()).isNull();
        verify(email, never()).sendMessageNow(any());
        verify(messages, never()).save(any());
    }

    @Test
    void aCandidateWhoMustNotBeContactedIsNeverEmailed() throws Exception {
        when(candidate.getStatus()).thenReturn("DO_NOT_CONTACT");
        assertThat(service.send(tenant, interview.getId(), Kind.INVITE, null, null).sent()).isFalse();
        verify(email, never()).sendMessageNow(any());
    }

    @Test
    void aMailServerThatIsDownIsReportedNotThrownAndNothingIsMarkedSent() throws Exception {
        doThrow(new RuntimeException("SMTP down")).when(email).sendMessageNow(any());
        InviteResult r = service.send(tenant, interview.getId(), Kind.INVITE, null, null);
        assertThat(r.sent()).isFalse();
        assertThat(r.note()).doesNotContain("SMTP");
        assertThat(interview.getInviteSentAt()).isNull();
        verify(messages, never()).save(any());
    }

    @Test
    void aReminderIsOnlySentOnceAndOnlyToAnInvitedCandidate() throws Exception {
        assertThat(service.sendReminder(tenant, interview.getId())).isFalse();          // never invited
        verify(email, never()).sendMessageNow(any());

        interview.markInvited();
        assertThat(service.sendReminder(tenant, interview.getId())).isTrue();
        assertThat(interview.getReminderSentAt()).isNotNull();
        assertThat(service.sendReminder(tenant, interview.getId())).isFalse();          // already reminded
        verify(email, times(1)).sendMessageNow(any());
    }

    @Test
    void movingTheInterviewClearsTheReminderSoTheNewTimeGetsOne() {
        interview.markInvited();
        interview.markReminded();
        interview.reschedule(Instant.now().plus(Duration.ofDays(3)), null, null, null, null);
        assertThat(interview.getReminderSentAt()).isNull();
    }

    @Test
    void aCancelledInterviewGetsNoReminder() {
        interview.markInvited();
        interview.finish("CANCELLED", null);
        assertThat(service.sendReminder(tenant, interview.getId())).isFalse();
    }

    @Test
    void theInviteCarriesTheReplyLinkWhenTheAppAddressIsKnownAndACancellationDoesNot() throws Exception {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "frontendUrl", "https://app.example/");
        service.send(tenant, interview.getId(), Kind.INVITE, null, null);
        assertThat(interview.getResponseToken()).isNotBlank();
        ArgumentCaptor<EmailService.Outgoing> sent = ArgumentCaptor.forClass(EmailService.Outgoing.class);
        verify(email).sendMessageNow(sent.capture());
        assertThat(sent.getValue().text()).contains("https://app.example/interview-reply/" + interview.getResponseToken());

        reset(email);
        service.send(tenant, interview.getId(), Kind.CANCEL, null, null);
        verify(email).sendMessageNow(sent.capture());
        assertThat(sent.getValue().text()).doesNotContain("interview-reply");
    }
}
