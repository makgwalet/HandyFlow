package za.co.handyflow.platform.contracting.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.contracting.application.internal.ContractEmailOutbox;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;

/** Sends queued contract emails once a minute, on one application instance at a time. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContractEmailOutboxScheduler {

    private final ContractEmailOutbox outbox;
    private final SchedulerLease lease;

    @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
    public void sweep() {
        try {
            lease.runExclusively("contracting-email-outbox", Duration.ofMinutes(5), () -> {
                int sent = outbox.processDue();
                if (sent > 0) log.info("Contract email outbox sent {} email(s)", sent);
            });
        } catch (RuntimeException e) {
            log.error("Contract email outbox sweep failed", e);
        }
    }

    @Scheduled(cron = "0 50 3 * * *", zone = "Africa/Johannesburg")
    public void purge() {
        try {
            lease.runExclusively("contracting-email-outbox-purge", Duration.ofMinutes(10), () -> log.info("Contract email outbox purged {} old row(s)", outbox.purgeOld()));
        } catch (RuntimeException e) {
            log.error("Contract email outbox purge failed", e);
        }
    }
}
