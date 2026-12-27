package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.warehousing.domain.model.WhseProfile;
import za.co.handyflow.platform.warehousing.domain.repository.WhseProfileRepository;

import java.time.Duration;

/**
 * Creates put-away tasks (and replenishment tasks for pick faces below their minimum) for stock that has landed on a dock or staging location, for every warehousing tenant,
 * so the worklist is current without anyone opening the screen. One tenant failing does not stop the others.
 * Safe to run at any time: stock already covered by an open task is skipped.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WhsePutawaySyncScheduler {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final WhseProfileRepository profileRepository;
    private final WhseTaskService taskService;
    private final WhseReplenService replenService;

    @Scheduled(fixedDelayString = "${handyflow.warehousing.putaway-sync-ms:300000}",
            initialDelayString = "${handyflow.warehousing.putaway-sync-initial-ms:60000}")
    public void syncAll() {
        SchedulerLease.run(lease, "warehousing.WhsePutawaySyncScheduler.syncAll", Duration.ofMinutes(10), this::syncAllNow);
    }

    void syncAllNow() {
        for (WhseProfile profile : profileRepository.findAll()) {
            try {
                int created = taskService.syncPutaway(TenantId.of(profile.getTenantId()));
                if (created > 0) {
                    log.info("[Warehousing] Put-away sync created {} task(s) tenant={}", created, profile.getTenantId());
                }
                int refills = replenService.sync(TenantId.of(profile.getTenantId()));
                if (refills > 0) {
                    log.info("[Warehousing] Replenishment sync created {} task(s) tenant={}", refills, profile.getTenantId());
                }
            } catch (Exception e) {
                log.error("[Warehousing] Put-away sync failed tenant={}: {}", profile.getTenantId(), e.getMessage(), e);
            }
        }
    }
}
