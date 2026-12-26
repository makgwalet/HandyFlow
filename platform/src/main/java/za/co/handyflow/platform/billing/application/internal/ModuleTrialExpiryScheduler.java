package za.co.handyflow.platform.billing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;

/**
 * Every night at 01:45 South African time, ends the module trials that have run out. Before the 02:00 account job on purpose: a new company's
 * module trials and account trial end together, and that job closes what is left without telling anyone.
 */
@Component
@RequiredArgsConstructor
class ModuleTrialExpiryScheduler {

    private final SchedulerLease lease;
    private final ModuleTrialExpiryService trials;

    @Scheduled(cron = "0 45 1 * * *", zone = "Africa/Johannesburg")
    void endExpiredTrials() {
        lease.runExclusively("billing-module-trial-expiry", Duration.ofMinutes(30), trials::endExpiredTrials);
    }
}
