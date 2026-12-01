package za.co.handyflow.platform.crm.application.internal;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.shared.TenantId;

/** Every morning, sends the scheduled reports that are due that day (Mondays for weekly, the 1st for monthly). */
@Slf4j
@Component
@RequiredArgsConstructor
public class CrmReportScheduler {
    /** Optional, so constructors and tests are unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.SchedulerLease lease;

    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");

    private final CustomerRepository customerRepository;
    private final ReportScheduleService reportService;

    @Scheduled(cron = "0 15 6 * * *", zone = "Africa/Johannesburg")
    public void sweep() {
        // One server runs it. Without the lease bean (a test) it just runs.
        if (lease == null) { sweepNow(); return; }
        lease.runExclusively("crm-report-digest", java.time.Duration.ofMinutes(60), this::sweepNow);
    }

    /** The work itself, without the lease. */
    public void sweepNow() {
        LocalDate today = LocalDate.now(ZONE);
        int total = 0;
        for (UUID tenantId : customerRepository.findDistinctActiveTenantIds()) {
            try {
                total += reportService.sendDue(TenantId.of(tenantId), today);
            } catch (Exception ex) {
                log.error("[CRM] Scheduled reports failed for tenant={}: {}", tenantId, ex.getMessage(), ex);
            }
        }
        log.info("[CRM] Scheduled report sweep complete: {} reports sent", total);
    }
}
