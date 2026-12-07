package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Fuel audit E7: one node runs each Fuel sweep. */
class FuelSchedulerLockTest {

    @Test
    void withoutALeaseTheTaskJustRuns() {
        AtomicInteger ran = new AtomicInteger();
        assertThat(FuelSchedulerLock.run(null, "x", Duration.ofMinutes(1), ran::incrementAndGet)).isTrue();
        assertThat(ran).hasValue(1);
    }

    @Test
    void asksTheLeaseUnderTheGivenNameAndHold() {
        SchedulerLease lease = mock(SchedulerLease.class);
        when(lease.runExclusively(eq("fuel-automation-daily"), eq(Duration.ofMinutes(30)), any())).thenReturn(true);
        assertThat(FuelSchedulerLock.run(lease, "fuel-automation-daily", Duration.ofMinutes(30), () -> {})).isTrue();
        verify(lease).runExclusively(eq("fuel-automation-daily"), eq(Duration.ofMinutes(30)), any());
    }

    @Test
    void aNodeThatDoesNotHoldTheLeaseDoesNotRunTheTask() {
        SchedulerLease lease = mock(SchedulerLease.class);          // runExclusively returns false and never runs the task
        AtomicInteger ran = new AtomicInteger();
        assertThat(FuelSchedulerLock.run(lease, "fuel-automation-daily", Duration.ofMinutes(30), ran::incrementAndGet)).isFalse();
        assertThat(ran).hasValue(0);
    }
}
