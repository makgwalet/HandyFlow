package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyPlacement;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyProfile;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementStageHistoryRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyProfileRepository;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** The nightly guarantee sweep: one lease holder at a time, and one company's failure no longer stops the others. */
class RecAgencyGuaranteeSchedulerTest {

    private final List<String> locks = new ArrayList<>();
    private final RecAgencyProfileRepository profiles = mock(RecAgencyProfileRepository.class);
    private final RecAgencyGuaranteeSweeper sweeper = mock(RecAgencyGuaranteeSweeper.class);

    private SchedulerLease lease(boolean granted) {
        return new SchedulerLease(null) {
            @Override public boolean runExclusively(String lockName, Duration maxHold, Runnable task) {
                locks.add(lockName);
                if (granted) task.run();
                return granted;
            }
        };
    }

    @Test
    void anInstanceWithoutTheLeaseTouchesNothing() {
        new RecAgencyGuaranteeScheduler(profiles, sweeper, lease(false)).sweepElapsedGuarantees();
        assertThat(locks).containsExactly(RecAgencyGuaranteeScheduler.LOCK);
        verifyNoInteractions(profiles, sweeper);
    }

    @Test
    void oneCompanysFailureDoesNotStopTheNext() {
        UUID bad = UUID.randomUUID(), good = UUID.randomUUID();
        when(profiles.findAll()).thenReturn(List.of(RecAgencyProfile.create(bad, "Bad Agency"), RecAgencyProfile.create(good, "Good Agency")));
        when(sweeper.sweepTenant(bad)).thenThrow(new IllegalStateException("boom"));
        when(sweeper.sweepTenant(good)).thenReturn(2);
        new RecAgencyGuaranteeScheduler(profiles, sweeper, lease(true)).sweepElapsedGuarantees();
        verify(sweeper).sweepTenant(bad);
        verify(sweeper).sweepTenant(good);
    }

    @Test
    void theSweeperCompletesOnlyElapsedGuarantees() {
        RecAgencyPlacementRepository placements = mock(RecAgencyPlacementRepository.class);
        RecAgencyPlacementStageHistoryRepository history = mock(RecAgencyPlacementStageHistoryRepository.class);
        UUID tenant = UUID.randomUUID();
        RecAgencyPlacement elapsed = RecAgencyPlacement.create(tenant, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        elapsed.markPlaced(new BigDecimal("100000"), new BigDecimal("10"), null);   // no guarantee period: elapsed at once
        RecAgencyPlacement running = RecAgencyPlacement.create(tenant, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        running.markPlaced(new BigDecimal("100000"), new BigDecimal("10"), 30);     // 30 days to go
        when(placements.findAllPlaced(tenant)).thenReturn(List.of(elapsed, running));

        int completed = new RecAgencyGuaranteeSweeper(placements, history).sweepTenant(tenant);

        assertThat(completed).isEqualTo(1);
        assertThat(elapsed.getStage()).isEqualTo("COMPLETED");
        assertThat(running.getStage()).isEqualTo("PLACED");
        verify(history, times(1)).save(any());
    }
}
