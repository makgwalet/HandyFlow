package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.Instant;

/**
 * P4: retries failed or stuck shift journals for the businesses that switched it on and set their own limit and spacing.
 * Posting is idempotent by key, so a repeat can never create a second journal. Off everywhere until a business turns it on.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PosPostingRetryScheduler {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final PosSettingsService settings;
    private final PosService posService;

    @Value("${pos.posting-retry.enabled:true}")
    private boolean enabled = true;

    @Scheduled(fixedDelayString = "${pos.posting-retry.interval-ms:300000}", initialDelayString = "${pos.posting-retry.initial-delay-ms:120000}")
    public void run() {
        if (!enabled) return;
        if (lease == null) { sweep(); return; }
        lease.runExclusively("pos-posting-retry", Duration.ofMinutes(10), this::sweep);
    }

    /** Public so a test can run it. Returns how many shifts were tried. */
    public int sweep() {
        int tried = 0;
        for (TenantId tenant : settings.tenantsAutoRetrying()) {
            try {
                tried += posService.autoRetryPostings(tenant, Instant.now());
            } catch (RuntimeException ex) {
                log.error("POS posting retry failed for tenant {}: {}", tenant, ex.getMessage());
            }
        }
        if (tried > 0) log.info("POS posting retry: shifts tried={}", tried);
        return tried;
    }
}
