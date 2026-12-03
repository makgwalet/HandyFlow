package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/** Daily: records how much of the Accountant module each practice uses. Changes nothing else and limits nothing. */
@Component
@RequiredArgsConstructor
public class UsageSnapshotScheduler {
    private static final Logger log = LoggerFactory.getLogger(UsageSnapshotScheduler.class);
    private final UsageService usage;

    @Scheduled(cron = "0 58 5 * * *", zone = "Africa/Johannesburg")
    public void run() {
        try {
            log.info("UsageSnapshotScheduler: usage recorded for {} practice(s)", usage.captureAll(LocalDate.now()));
        } catch (RuntimeException e) {
            log.error("UsageSnapshotScheduler failed", e);
        }
    }
}
