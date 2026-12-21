package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.LocalDate;

/** Every night at 01:30 South African time: roll deadlines forward, turn expiries into renewals, mark missed. One application instance at a time. */
@Component
@RequiredArgsConstructor
public class ComplianceDeadlineScheduler {

    private final SchedulerLease lease;
    private final ComplianceDeadlineMaintenanceService maintenance;

    @Scheduled(cron = "0 30 1 * * *", zone = "Africa/Johannesburg")
    public void nightly() {
        lease.runExclusively("cs-deadline-roll", Duration.ofMinutes(90), () -> maintenance.runAll(LocalDate.now(BusinessTime.DEFAULT_ZONE)));
    }
}
