package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.LocalDate;

/** Daily at 05:50 South African time: records how much of the module each practice uses. Changes nothing else and limits nothing. */
@Slf4j
@Component
@RequiredArgsConstructor
public class CsUsageScheduler {

    private final CsUsageService usage;
    private final SchedulerLease lease;

    @Scheduled(cron = "0 50 5 * * *", zone = "Africa/Johannesburg")
    public void run() {
        try {
            lease.runExclusively("cs-usage-snapshot", Duration.ofMinutes(15),
                    () -> log.info("[ComplianceServices] usage recorded for {} practice(s)", usage.captureAll(LocalDate.now(BusinessTime.DEFAULT_ZONE))));
        } catch (RuntimeException e) {
            log.error("Compliance usage snapshot run failed", e);
        }
    }
}
