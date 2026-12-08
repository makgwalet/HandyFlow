package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import za.co.handyflow.platform.shared.SchedulerLease;

/** Daily: records the Needs attention counts for every practice, for the trends. Changes nothing else. */
@Component
@RequiredArgsConstructor
public class AttentionSnapshotScheduler {
    private static final Logger log = LoggerFactory.getLogger(AttentionSnapshotScheduler.class);
    private final AttentionSnapshotService snapshots;
    private final SchedulerLease lease;

    @Scheduled(cron = "0 55 5 * * *", zone = "Africa/Johannesburg")
    public void run() {
        try {
            lease.runExclusively("accountant-attention-snapshot", Duration.ofMinutes(15), () -> {
                int n = snapshots.captureAll(LocalDate.now());
                log.info("AttentionSnapshotScheduler: snapshot taken for {} practice(s)", n);
            });
        } catch (RuntimeException e) {
            log.error("AttentionSnapshotScheduler failed", e);
        }
    }
}
