package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyPlacement;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyPlacementStageHistory;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementStageHistoryRepository;

import java.util.UUID;

/**
 * Completes the elapsed guarantees of ONE company in ONE transaction. Kept as its own bean so the transaction really applies (a
 * call from inside the scheduler class would bypass it): a problem in one company's placements rolls back only that company.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecAgencyGuaranteeSweeper {

    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyPlacementStageHistoryRepository stageHistoryRepo;

    /** @return how many placements were completed */
    @Transactional
    public int sweepTenant(UUID tenantId) {
        int completed = 0;
        for (RecAgencyPlacement placement : placementRepo.findAllPlaced(tenantId)) {
            if (placement.guaranteePeriodElapsed()) {
                placement.completeGuaranteePeriod();
                placementRepo.save(placement);
                stageHistoryRepo.save(RecAgencyPlacementStageHistory.record(
                        placement.getId(), "PLACED", "COMPLETED",
                        "Guarantee period elapsed without incident (automated)", null));
                completed++;
            }
        }
        return completed;
    }
}
