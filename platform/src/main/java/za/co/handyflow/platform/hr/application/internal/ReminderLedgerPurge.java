package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import za.co.handyflow.platform.shared.SchedulerLease;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;

/** Forgets reminders older than two weeks. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReminderLedgerPurge {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    static final int KEEP_DAYS = 14;

    private final ReminderLedger ledger;
    private final SchedulerLease lease;

    @Scheduled(cron = "0 20 3 * * *", zone = "Africa/Johannesburg")
    public void run() {
        // One server at a time: with several instances running, a second would repeat the work (and send the reminders twice).
        lease.runExclusively("hr-reminder-ledger-purge", Duration.ofMinutes(30), this::sweep);
    }

    void sweep() {
        try {
            int n = ledger.purgeBefore(LocalDate.now(SAST).minusDays(KEEP_DAYS));
            if (n > 0) log.info("Forgot {} old reminder record(s)", n);
        } catch (RuntimeException e) {
            log.error("Reminder clean-up failed: {}", e.getMessage());
        }
    }
}
