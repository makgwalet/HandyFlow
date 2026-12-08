package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Nightly 02:15 SAST: deletes GPS positions older than {@code fleet.telematics.position-retention-days}
 * (default 90). Positions are by far the highest-volume table in Fleet; events, which are what people
 * actually refer back to, are kept indefinitely. The delete is bounded per run so a first run on a
 * large backlog doesn't hold a long lock — it simply catches up over successive nights.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FleetTelematicsScheduler {

    private static final int MAX_DELETE_PER_RUN = 2_000_000;
    private static final int BATCH = 50_000;

    private final JdbcTemplate jdbc;

    @Value("${fleet.telematics.position-retention-days:90}")
    private int retentionDays;

    /** Optional, so constructors and tests are unchanged. One node runs the purge. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.SchedulerLease lease;

    @Scheduled(cron = "0 15 2 * * *", zone = "Africa/Johannesburg")
    public void purgeOldPositions() {
        if (lease == null) runPurge();
        else lease.runExclusively("fleet-telematics-purge", java.time.Duration.ofHours(2), this::runPurge);
    }

    /** Deletes in small batches so no single statement holds locks or bloats the table in one go. */
    void runPurge() {
        Timestamp cutoff = Timestamp.from(Instant.now().minus(retentionDays, ChronoUnit.DAYS));
        int total = 0;
        while (total < MAX_DELETE_PER_RUN) {
            int deleted = jdbc.update(
                    "DELETE FROM fleet_telematics_positions WHERE id IN ("
                            + "SELECT id FROM fleet_telematics_positions WHERE recorded_at < ? LIMIT ?)",
                    cutoff, BATCH);
            total += deleted;
            if (deleted < BATCH) break;
        }
        log.info("Telematics position purge complete — retention={} days, deleted={}", retentionDays, total);
    }
}
