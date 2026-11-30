package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;

/** Sends queued SMS reminders every few minutes, on one application instance at a time. */
@Slf4j
@Component
@RequiredArgsConstructor
public class SmsReminderScheduler {

    private final SmsReminderService service;
    private final SchedulerLease lease;

    @Scheduled(fixedDelay = 180_000, initialDelay = 90_000)
    public void sweep() {
        try {
            lease.runExclusively("invoicing-sms-outbox", Duration.ofMinutes(5), () -> {
                int sent = service.processDue();
                if (sent > 0) log.info("SMS reminders sent: {}", sent);
            });
        } catch (RuntimeException e) {
            log.error("SMS reminder sweep failed", e);
        }
    }
}
