package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterview;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInterviewRepository;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecruitmentAgencyInterviewReminderSchedulerTest {

    // 08:00 and 02:00 in South Africa
    private static final Instant MORNING = Instant.parse("2026-12-02T06:00:00Z");
    private static final Instant NIGHT = Instant.parse("2026-12-02T00:00:00Z");

    @Test
    void remindersOnlyGoOutInTheDaytimeInSouthAfricanTime() {
        assertThat(RecruitmentAgencyInterviewReminderScheduler.daytime(MORNING)).isTrue();
        assertThat(RecruitmentAgencyInterviewReminderScheduler.daytime(NIGHT)).isFalse();
        assertThat(RecruitmentAgencyInterviewReminderScheduler.daytime(Instant.parse("2026-12-02T19:30:00Z"))).isFalse(); // 21:30
    }

    @Test
    void nothingIsLookedUpAtNight() {
        RecAgencyInterviewRepository repo = mock(RecAgencyInterviewRepository.class);
        RecruitmentAgencyInterviewReminderScheduler s = new RecruitmentAgencyInterviewReminderScheduler(repo, mock(RecruitmentAgencyInterviewMailService.class), mock(SchedulerLease.class));
        assertThat(s.run(NIGHT)).isZero();
        verifyNoInteractions(repo);
    }

    @Test
    void eachDueInterviewIsHandledAndOneFailureDoesNotStopTheRest() {
        RecAgencyInterviewRepository repo = mock(RecAgencyInterviewRepository.class);
        RecruitmentAgencyInterviewMailService mail = mock(RecruitmentAgencyInterviewMailService.class);
        UUID tenant = UUID.randomUUID();
        RecAgencyInterview a = RecAgencyInterview.book(tenant, UUID.randomUUID(), UUID.randomUUID(), 1, "PHONE", MORNING.plusSeconds(20 * 3600), 60, null, null, null, null);
        RecAgencyInterview b = RecAgencyInterview.book(tenant, UUID.randomUUID(), UUID.randomUUID(), 1, "PHONE", MORNING.plusSeconds(21 * 3600), 60, null, null, null, null);
        when(repo.findDueForReminder(any(), any(), any())).thenReturn(List.of(a, b));
        when(mail.sendReminder(tenant, a.getId())).thenThrow(new RuntimeException("boom"));
        when(mail.sendReminder(tenant, b.getId())).thenReturn(true);

        RecruitmentAgencyInterviewReminderScheduler s = new RecruitmentAgencyInterviewReminderScheduler(repo, mail, mock(SchedulerLease.class));
        assertThat(s.run(MORNING)).isEqualTo(1);
        verify(mail).sendReminder(tenant, b.getId());
    }
}
