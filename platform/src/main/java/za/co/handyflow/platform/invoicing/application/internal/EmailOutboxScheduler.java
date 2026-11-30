package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;

/** Sends queued customer emails once a minute, on one application instance at a time. */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailOutboxScheduler {

    private final EmailOutboxService outbox;
    private final SchedulerLease lease;

    @Scheduled(fixedDelay = 60_000, initialDelay = 40_000)
    public void sweep() {
        try {
            lease.runExclusively("invoicing-email-outbox", Duration.ofMinutes(5), () -> {
                int sent = outbox.processDue();
                if (sent > 0) log.info("Customer email outbox sent {} email(s)", sent);
            });
        } catch (RuntimeException e) {
            log.error("Customer email outbox sweep failed", e);
        }
    }

    @Scheduled(cron = "0 40 3 * * *", zone = "Africa/Johannesburg")
    public void purge() {
        try {
            lease.runExclusively("invoicing-email-outbox-purge", Duration.ofMinutes(10), () -> log.info("Customer email outbox purged {} old row(s)", outbox.purgeOld()));
        } catch (RuntimeException e) {
            log.error("Customer email outbox purge failed", e);
        }
    }
}
