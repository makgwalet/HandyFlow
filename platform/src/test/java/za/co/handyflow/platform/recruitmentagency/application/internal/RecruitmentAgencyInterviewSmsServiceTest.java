package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.InviteResult;
import za.co.handyflow.platform.shared.SmsService;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class RecruitmentAgencyInterviewSmsServiceTest {

    private final UUID tenant = UUID.randomUUID(), roleId = UUID.randomUUID(), candidateId = UUID.randomUUID();
    private RecAgencyCandidateMessageRepository messages;
    private SmsService sms;
    private RecAgencyCandidate candidate;
    private RecAgencyInterview interview;
    private RecruitmentAgencyInterviewSmsService service;

    @BeforeEach
    void setUp() {
        RecAgencyInterviewRepository interviews = mock(RecAgencyInterviewRepository.class);
        RecAgencyCandidateRepository candidates = mock(RecAgencyCandidateRepository.class);
        RecAgencyRequisitionRepository requisitions = mock(RecAgencyRequisitionRepository.class);
        messages = mock(RecAgencyCandidateMessageRepository.class);
        RecAgencyProfileRepository profiles = mock(RecAgencyProfileRepository.class);
        sms = mock(SmsService.class);
        service = new RecruitmentAgencyInterviewSmsService(interviews, candidates, requisitions, messages, profiles, sms);
        ReflectionTestUtils.setField(service, "frontendUrl", "https://app.example");

        interview = RecAgencyInterview.book(tenant, roleId, candidateId, 1, "PHONE", Instant.now().plus(Duration.ofDays(1)), 30, null, null, null, null);
        when(interviews.findByTenantAndId(tenant, interview.getId())).thenReturn(Optional.of(interview));
        candidate = mock(RecAgencyCandidate.class);
        when(candidate.getId()).thenReturn(candidateId);
        when(candidate.getFullName()).thenReturn("Jane Mokoena");
        when(candidate.getPhone()).thenReturn("082 555 0100");
        when(candidate.getStatus()).thenReturn("ACTIVE");
        when(candidates.findByTenantAndId(tenant, candidateId)).thenReturn(Optional.of(candidate));
        RecAgencyRequisition role = mock(RecAgencyRequisition.class);
        when(role.getTitle()).thenReturn("Fleet Manager");
        when(requisitions.findByTenantAndId(tenant, roleId)).thenReturn(Optional.of(role));
        RecAgencyProfile agency = mock(RecAgencyProfile.class);
        when(agency.getAgencyName()).thenReturn("Vuka Recruitment");
        when(profiles.findByTenantId(tenant)).thenReturn(Optional.of(agency));
        when(sms.send(anyString(), anyString())).thenReturn(true);
    }

    @Test
    void theTextCarriesTheReplyLinkIsNotedInTheLogAndMarksTheInterview() {
        InviteResult r = service.send(tenant, interview.getId(), null, "Thandi");
        assertThat(r.sent()).isTrue();
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(sms).send(org.mockito.ArgumentMatchers.eq("082 555 0100"), text.capture());
        assertThat(text.getValue()).contains("Fleet Manager").contains("https://app.example/interview-reply/" + interview.getResponseToken());
        assertThat(interview.getSmsSentAt()).isNotNull();
        ArgumentCaptor<RecAgencyCandidateMessage> logged = ArgumentCaptor.forClass(RecAgencyCandidateMessage.class);
        verify(messages).save(logged.capture());
        assertThat(logged.getValue().getChannel()).isEqualTo("SMS");
        assertThat(logged.getValue().getDirection()).isEqualTo("SENT");
    }

    @Test
    void noPhoneNumberOrAContactBlockMeansNoText() {
        when(candidate.getPhone()).thenReturn(" ");
        assertThat(service.send(tenant, interview.getId(), null, null).note()).contains("No phone number");
        when(candidate.getPhone()).thenReturn("0825550100");
        when(candidate.getStatus()).thenReturn("DO_NOT_CONTACT");
        assertThat(service.send(tenant, interview.getId(), null, null).sent()).isFalse();
        verify(sms, never()).send(anyString(), anyString());
    }

    @Test
    void aProviderThatRefusesOrFailsLeavesTheInterviewUntouched() {
        when(sms.send(anyString(), anyString())).thenReturn(false);
        assertThat(service.send(tenant, interview.getId(), null, null).sent()).isFalse();
        when(sms.send(anyString(), anyString())).thenThrow(new RuntimeException("down"));
        assertThat(service.send(tenant, interview.getId(), null, null).sent()).isFalse();
        assertThat(interview.getSmsSentAt()).isNull();
        verify(messages, never()).save(any());
    }

    @Test
    void anInterviewThatIsNoLongerBookedIsNotTexted() {
        interview.finish("DONE", null);
        assertThat(service.send(tenant, interview.getId(), null, null).sent()).isFalse();
        verify(sms, never()).send(anyString(), anyString());
    }
}
