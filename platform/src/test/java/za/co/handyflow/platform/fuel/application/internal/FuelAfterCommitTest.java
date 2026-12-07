package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

/** Fuel audit E1: a side-effect must not be able to fail or roll back the action that triggered it. */
class FuelAfterCommitTest {

    final FuelAfterCommit afterCommit = new FuelAfterCommit(mock(PlatformTransactionManager.class));

    @BeforeEach void open()  { TransactionSynchronizationManager.initSynchronization(); }
    @AfterEach  void close() { if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization(); }

    private void commit() {
        List<TransactionSynchronization> syncs = new ArrayList<>(TransactionSynchronizationManager.getSynchronizations());
        syncs.forEach(TransactionSynchronization::afterCommit);
    }

    @Test
    void waitsForTheCommit() {
        AtomicInteger ran = new AtomicInteger();
        afterCommit.run("test", ran::incrementAndGet);
        assertThat(ran).hasValue(0);
        commit();
        assertThat(ran).hasValue(1);
    }

    @Test
    void neverRunsWhenTheMainActionRollsBack() {
        AtomicInteger ran = new AtomicInteger();
        afterCommit.run("test", ran::incrementAndGet);
        // A rollback never calls afterCommit.
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        assertThat(ran).hasValue(0);
    }

    @Test
    void aFailingSideEffectDoesNotReachTheCaller() {
        afterCommit.run("test", () -> { throw new IllegalStateException("approvals engine down"); });
        assertThatCode(this::commit).doesNotThrowAnyException();
    }

    @Test
    void withNoTransactionItRunsAtOnceAndStillSwallowsFailures() {
        TransactionSynchronizationManager.clearSynchronization();
        AtomicInteger ran = new AtomicInteger();
        afterCommit.run("test", ran::incrementAndGet);
        assertThat(ran).hasValue(1);
        assertThatCode(() -> afterCommit.run("test", () -> { throw new IllegalStateException("x"); })).doesNotThrowAnyException();
    }
}
