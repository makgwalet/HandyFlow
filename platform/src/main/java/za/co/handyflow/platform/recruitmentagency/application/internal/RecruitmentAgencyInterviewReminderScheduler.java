package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterview;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewInvite;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInterviewRepository;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * Reminds candidates the day before an interview. Runs hourly in the daytime only, so nobody is emailed in the middle of the night,
 * and only for interviews the candidate was already invited to. An interview booked less than a few hours ahead gets no reminder,
 * since the invitation itself is the reminder.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecruitmentAgencyInterviewReminderScheduler {

    static final Duration LEAD = Duration.ofHours(24);
    static final Duration TOO_LATE = Duration.ofHours(2);
    static final Duration INVITE_AGE = Duration.ofHours(3);
    static final int FIRST_HOUR = 7;
    static final int LAST_HOUR = 20;

    private final RecAgencyInterviewRepository interviewRepo;
    private final RecruitmentAgencyInterviewMailService mail;
    private final SchedulerLease lease;

    @Scheduled(cron = "0 5 * * * *", zone = "Africa/Johannesburg")
    public void remind() {
        lease.runExclusively("reca-interview-reminders", Duration.ofMinutes(10), () -> run(Instant.now()));
    }

    /** True when it is a sensible hour to email people, in South African time. */
    static boolean daytime(Instant now) {
        int hour = ZonedDateTime.ofInstant(now, RecAgencyInterviewInvite.ZONE).getHour();
        return hour >= FIRST_HOUR && hour <= LAST_HOUR;
    }

    int run(Instant now) {
        if (!daytime(now)) return 0;
        List<RecAgencyInterview> due = interviewRepo.findDueForReminder(now.plus(TOO_LATE), now.plus(LEAD), now.minus(INVITE_AGE));
        int sent = 0;
        for (RecAgencyInterview i : due) {
            try {
                if (mail.sendReminder(i.getTenantId(), i.getId())) sent++;
            } catch (Exception e) {
                log.error("Interview reminder failed interview={}: {}", i.getId(), e.getMessage(), e);
            }
        }
        if (sent > 0) log.info("Interview reminders sent: {}", sent);
        return sent;
    }
}
