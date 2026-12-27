package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;

import za.co.handyflow.platform.shared.SchedulerLease;

/** Daily: reminds risk owners that an acceptance is ending, and reopens accepted risks whose end date has passed (V1132). A failure is logged and never stops the other step. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RiskAcceptanceScheduler {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final RiskAcceptanceService service;

    @Scheduled(cron = "0 45 7 * * *", zone = "Africa/Johannesburg")
    public void daily() {
        SchedulerLease.run(lease, "internalaudit.RiskAcceptanceScheduler.daily", Duration.ofMinutes(60), this::dailyNow);
    }

    void dailyNow() { sweep(LocalDate.now(ZoneId.of("Africa/Johannesburg"))); }

    public int sweep(LocalDate today) {
        int n = 0;
        try { n += service.remindEnding(today); } catch (Exception e) { log.error("[InternalAudit] Acceptance reminder sweep failed: {}", e.getMessage(), e); }
        try { n += service.expireDue(today); } catch (Exception e) { log.error("[InternalAudit] Acceptance expiry sweep failed: {}", e.getMessage(), e); }
        return n;
    }
}
