package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import za.co.handyflow.platform.shared.SchedulerLease;

/** Daily: records how much of the Accountant module each practice uses. Changes nothing else and limits nothing. */
@Component
@RequiredArgsConstructor
public class UsageSnapshotScheduler {
    private static final Logger log = LoggerFactory.getLogger(UsageSnapshotScheduler.class);
    private final UsageService usage;
    private final SchedulerLease lease;

    @Scheduled(cron = "0 58 5 * * *", zone = "Africa/Johannesburg")
    public void run() {
        try {
            lease.runExclusively("accountant-usage-snapshot", Duration.ofMinutes(15), () -> {
                log.info("UsageSnapshotScheduler: usage recorded for {} practice(s)", usage.captureAll(LocalDate.now()));
            });
        } catch (RuntimeException e) {
            log.error("UsageSnapshotScheduler failed", e);
        }
    }
}
