package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/** Daily: records the Needs attention counts for every practice, for the trends. Changes nothing else. */
@Component
@RequiredArgsConstructor
public class AttentionSnapshotScheduler {
    private static final Logger log = LoggerFactory.getLogger(AttentionSnapshotScheduler.class);
    private final AttentionSnapshotService snapshots;

    @Scheduled(cron = "0 55 5 * * *", zone = "Africa/Johannesburg")
    public void run() {
        try {
            int n = snapshots.captureAll(LocalDate.now());
            log.info("AttentionSnapshotScheduler: snapshot taken for {} practice(s)", n);
        } catch (RuntimeException e) {
            log.error("AttentionSnapshotScheduler failed", e);
        }
    }
}
