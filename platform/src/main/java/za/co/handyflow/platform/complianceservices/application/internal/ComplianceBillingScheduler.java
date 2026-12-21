package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.LocalDate;

/** Every night at 02:15 South African time: renew agreements that are due and make the bills that are missing. One application instance at a time. */
@Component
@RequiredArgsConstructor
public class ComplianceBillingScheduler {

    private final SchedulerLease lease;
    private final ComplianceBillingRunService run;

    @Scheduled(cron = "0 15 2 * * *", zone = "Africa/Johannesburg")
    public void nightly() {
        lease.runExclusively("cs-billing-run", Duration.ofMinutes(60), () -> run.runAll(LocalDate.now(BusinessTime.DEFAULT_ZONE)));
    }
}
