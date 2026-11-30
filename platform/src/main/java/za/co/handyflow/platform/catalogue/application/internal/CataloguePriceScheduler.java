package za.co.handyflow.platform.catalogue.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SchedulerLease;

import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Puts scheduled price changes into force just after midnight (South African time). A missed night is caught up the next.
 * Only one server runs it at a time, and each change is applied in its own transaction, so one bad row never holds back the others.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CataloguePriceScheduler {

    private final CataloguePricingService pricing;

    /** Optional so the constructor other code and tests use is unchanged. */
    @Autowired(required = false)
    private SchedulerLease lease;

    /** Optional too: the digest of what took effect. */
    @Autowired(required = false)
    private CatalogueNotifier notifier;

    @Scheduled(cron = "0 5 0 * * *", zone = "Africa/Johannesburg")
    public void applyDue() {
        if (lease == null) { run(); return; }
        lease.runExclusively("catalogue-price-apply", Duration.ofMinutes(30), this::run);
    }

    /** @return how many changes took effect. */
    int run() {
        int applied = 0, failed = 0;
        Map<TenantId, List<String>> digest = new LinkedHashMap<>();
        try {
            for (UUID id : pricing.dueChangeIds()) {
                try {
                    var done = pricing.applyOneLine(id);
                    if (done != null) { applied++; digest.computeIfAbsent(done.tenantId(), k -> new ArrayList<>()).add(done.line()); }
                } catch (RuntimeException e) {
                    failed++;
                    log.error("Could not apply scheduled catalogue price change {}; it will be retried tomorrow", id, e);
                }
            }
        } catch (RuntimeException e) {
            log.error("Applying scheduled catalogue prices failed; it will be retried tomorrow", e);
        }
        if (notifier != null) digest.forEach(notifier::pricesApplied);
        if (applied > 0 || failed > 0) log.info("Scheduled catalogue prices: {} applied, {} failed", applied, failed);
        return applied;
    }
}
