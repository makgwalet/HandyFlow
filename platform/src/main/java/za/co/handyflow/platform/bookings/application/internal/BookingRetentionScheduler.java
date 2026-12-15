package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.util.UUID;

/**
 * Nightly: for each business that set a retention period, removes the personal details of finished appointments older than that.
 * A business with no period set is never touched. {@code bookings.retention.enabled=false} switches the job off.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingRetentionScheduler {

    private final BookingPrivacyService privacy;
    private final FeatureGuard featureGuard;
    private final SchedulerLease lease;

    @Value("${bookings.retention.enabled:true}")
    private boolean enabled = true;

    @Scheduled(cron = "0 30 2 * * *", zone = "Africa/Johannesburg")
    public void sweep() {
        if (!enabled) return;
        lease.runExclusively("bookings-retention", Duration.ofMinutes(30), () -> {
            int total = 0;
            for (UUID t : privacy.tenantsWithRetention()) {
                try {
                    TenantId tenant = TenantId.of(t);
                    if (!featureGuard.hasModuleFor(tenant, "bookings")) continue;
                    total += privacy.applyRetention(tenant);
                } catch (RuntimeException e) {
                    log.error("[Bookings] Retention failed for tenant {}: {}", t, e.getMessage(), e);
                }
            }
            if (total > 0) log.info("[Bookings] Retention cleared {} booking(s)", total);
        });
    }
}
